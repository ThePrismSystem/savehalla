package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.areEmpty
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.holdsSave
import io.github.theprismsystem.savehalla.core.backup.withConflict
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/** [pulled] counts the saves and states that came down. [stop] ends the run. */
internal class Pulls(
    val pulled: Int = 0,
    val deferred: List<String> = emptyList(),
    val stop: BackupOutcome? = null,
)

/** What can turn a pull into a question: another game with the same save, as [common] tells, and the save's [date]. */
internal class PullQuestions(
    val common: CommonSaves,
    val date: (GameTarget, Map<String, FileEntry>) -> Long?,
)

/**
 * Brings down what the steps want from RomM, unless the emulator is running. Then it all waits. The
 * player can start it between pulls or during a download, so each pull asks again right before it
 * writes. What's left then waits too. [afterSave] hears of each save as soon as it's in place, and gives
 * the game's save files as they are then.
 */
internal class TwoWayPulls(
    private val twoWay: TwoWay,
    private val records: JsonFileStore<SyncRecords>,
    private val input: TwoWayInput,
    private val questions: PullQuestions,
    private val afterSave: suspend (GameTarget) -> Map<String, FileEntry>,
) {
    private var pulled = 0
    private val deferred = mutableListOf<String>()

    /** What earlier pulls wrote or put back, as it is since: a memory card can hold the next game's save too. */
    private val written = HashMap<String, FileEntry>()

    suspend fun pull(steps: List<TwoWayStep>): Pulls {
        var stop: BackupOutcome? = null
        // Of games that share a save, the one with the newest goes first.
        val newest =
            compareByDescending<TwoWayStep> {
                it.decision.remoteSave
                    ?.updatedAt
                    ?.let(RommTime::epochMs)
            }
        val queue = steps.filter { it.pulls() }.sortedWith(newest).iterator()
        while (stop == null && queue.hasNext()) {
            val step = queue.next()
            stop =
                try {
                    pullGame(step)
                } catch (e: HelperUnavailable) {
                    // No fault of the game's: the whole run goes again once the helper is back.
                    BackupOutcome.Retry(e.message.orEmpty(), step.path)
                }
            if (deferred.isNotEmpty()) queue.forEachRemaining { deferred += it.path }
        }
        return Pulls(pulled, deferred, stop)
    }

    /** One pull: of the save, for a null [state], or of a state. */
    private class Pull(
        val state: StateDecision?,
        val run: suspend () -> PullOutcome,
    )

    private suspend fun pullsOf(step: TwoWayStep): List<Pull> {
        val target = step.decision.target
        val saves = input.plan.entries[step.path].orEmpty()
        val comesDown = step.save == SyncAction.DOWNLOAD && !isInTheWay(target)
        val save =
            step.decision.remoteSave?.takeIf { comesDown }?.let { remote ->
                val overwrite = step.saveAnswer == Choice.KEEP_ROMM || step.again || saves.areEmpty()
                when (weighed(step, remote)) {
                    // The next sync sends the newer save up for this game.
                    Weighed.OLDER -> null
                    Weighed.UNSURE -> Pull(null) { PullOutcome.Conflict }
                    Weighed.FINE ->
                        Pull(null) {
                            val seen = saves.mapValues { (path, entry) -> written[path] ?: entry }
                            val here = SaveFiles(seen) { filesNow(step.path, null).keys }
                            twoWay.puller.pullSave(input.pass, target, remote, here, overwrite)
                        }
                }
            }
        val states =
            step.states.filter { it.second == SyncAction.DOWNLOAD }.mapNotNull { (state, _) ->
                val seen = input.snapshot.entries[state.path]
                state.remote?.let { remote ->
                    Pull(state) {
                        twoWay.puller.pullState(input.pass, target, state, remote, seen)
                    }
                }
            }
        return listOfNotNull(save) + states
    }

    /**
     * Whether a save that the last pull found in its way is still on the card that games share, and the player has yet
     * to say whose it is.
     */
    private fun isInTheWay(target: GameTarget): Boolean {
        val run = input.pass.run
        val all = records.read()
        val error = all.game(run.pkg, target.game.path)?.errors?.pull ?: return false
        return all.unclaimed
            .filter { it.pkg == run.pkg && it.layout == run.definition.layout && it.platform == target.game.platform }
            .any { Refusal.Exists.isOver(error, it.name) }
    }

    /**
     * What [remote] is next to a save that this run brought down for another game. The player's answer stands. While
     * no save is here, the newest one of the games with this ID comes down.
     */
    private suspend fun weighed(
        step: TwoWayStep,
        remote: RommSave,
    ): Weighed {
        val target = step.decision.target
        val isAlone = step.saveAnswer != null || questions.common.namesakes(target).isEmpty()
        if (isAlone) return Weighed.FINE
        val plan = if (pulled == 0) input.plan else input.rescan().second
        val files = { game: GameTarget -> plan.entries[game.game.path].orEmpty().keys }
        val isStillBlank = step.isBlank && plan.entries[step.path] == input.plan.entries[step.path]
        return when {
            isStillBlank || !plan.holdsSave(step.path) ->
                if (questions.common.isOldOfAnother(target, remote, files)) Weighed.OLDER else Weighed.FINE
            pulled == 0 && !step.again -> Weighed.FINE
            else -> questions.common.weigh(target, remote, records.read().forPackage(input.pass.run.pkg), files)
        }
    }

    /** Pulls the game's save and states. Returns a stop for the whole run, or null to go on. */
    private suspend fun pullGame(step: TwoWayStep): BackupOutcome? {
        var stop: BackupOutcome? = null
        val queue = pullsOf(step).iterator()
        while (stop == null && deferred.isEmpty() && queue.hasNext()) {
            val pull = queue.next()
            val outcome = if (input.pass.proceed()) pull.run() else PullOutcome.Running
            stop = noted(outcome, step)
            if (outcome == PullOutcome.Pulled && pull.state == null) written += afterSave(step.decision.target)
            if (outcome is PullOutcome.Failed) noteBack(outcome.putBack)
            if (outcome == PullOutcome.Conflict) conflicted(step, pull.state)
        }
        return stop
    }

    /** Notes the [files] that went back after a failed pull, unless they were no longer those this run knows of. */
    private fun noteBack(files: Map<String, PutBackFile>) {
        written +=
            files
                .filter { (path, file) ->
                    !SaveSnapshot.differs(file.was, written[path] ?: input.snapshot.entries[path])
                }.mapValues { it.value.now }
    }

    /** Counts how a pull of [step] went. Returns a stop for the whole run, or null. */
    private fun noted(
        outcome: PullOutcome,
        step: TwoWayStep,
    ): BackupOutcome? =
        when (outcome) {
            PullOutcome.Pulled -> null.also { pulled++ }
            PullOutcome.Running -> null.also { deferred += step.path }
            is PullOutcome.Failed, PullOutcome.Incomplete, PullOutcome.Conflict -> null
            is PullOutcome.NeedsProfile -> BackupOutcome.NeedsProfile(outcome.profiles)
            PullOutcome.SignedOut -> BackupOutcome.SignedOut
            is PullOutcome.Retry -> BackupOutcome.Retry(outcome.reason, step.path)
        }

    /** Asks about the save, or [state], with the files as they are now: an answer holds only for those it was about. */
    private suspend fun conflicted(
        step: TwoWayStep,
        state: StateDecision?,
    ) {
        val files = filesNow(step.path, state)
        val changedAt = if (state == null) questions.date(step.decision.target, files) else files.changedAtMs()
        val conflict = step.conflict(input.pass.run.pkg, state, files, changedAt)
        records.update { it.withConflict(conflict) }
    }

    /** The files of the save of the game at [path], or of its [state], as a new look finds them. */
    private suspend fun filesNow(
        path: String,
        state: StateDecision?,
    ): Map<String, FileEntry> {
        val (snapshot, plan) = input.rescan()
        return if (state == null) plan.entries[path].orEmpty() else snapshot.entries.filterKeys { it == state.path }
    }
}
