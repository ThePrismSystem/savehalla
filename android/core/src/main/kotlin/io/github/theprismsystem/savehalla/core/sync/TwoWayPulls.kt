package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.withConflict
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/** [pulled] counts the saves and states that came down. [stop] ends the run. */
internal class Pulls(
    val pulled: Int = 0,
    val deferred: List<String> = emptyList(),
    val stop: BackupOutcome? = null,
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
    private val afterSave: suspend (GameTarget) -> Map<String, FileEntry>,
) {
    private var pulled = 0
    private val deferred = mutableListOf<String>()

    /** What earlier pulls wrote or put back, as it is since: a memory card can hold the next game's save too. */
    private val written = HashMap<String, FileEntry>()

    suspend fun pull(steps: List<TwoWayStep>): Pulls {
        var stop: BackupOutcome? = null
        val queue = steps.filter { it.pulls() }.iterator()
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

    /** One pull: of the save, for a null [state], or of a state. [local] are the files it was decided over. */
    private class Pull(
        val state: StateDecision?,
        val local: Map<String, FileEntry>,
        val run: suspend () -> PullOutcome,
    )

    private fun pullsOf(step: TwoWayStep): List<Pull> {
        val target = step.decision.target
        val saves = input.plan.entries[step.path].orEmpty()
        val save =
            step.decision.remoteSave?.takeIf { step.save == SyncAction.DOWNLOAD }?.let { remote ->
                val overwrite = step.saveAnswer == Choice.KEEP_ROMM || step.again
                Pull(null, saves) {
                    val seen = saves.mapValues { (path, entry) -> written[path] ?: entry }
                    twoWay.puller.pullSave(input.pass, target, remote, SaveFiles(seen), overwrite)
                }
            }
        val states =
            step.states.filter { it.second == SyncAction.DOWNLOAD }.mapNotNull { (state, _) ->
                val seen = input.snapshot.entries[state.path]
                state.remote?.let { remote ->
                    Pull(state, input.stateEntry(state)) {
                        twoWay.puller.pullState(input.pass, target, state, remote, seen)
                    }
                }
            }
        return listOfNotNull(save) + states
    }

    /** Pulls the game's save and states. Returns a stop for the whole run, or null to go on. */
    private suspend fun pullGame(step: TwoWayStep): BackupOutcome? {
        var stop: BackupOutcome? = null
        val queue = pullsOf(step).iterator()
        while (stop == null && deferred.isEmpty() && queue.hasNext()) {
            val pull = queue.next()
            val outcome = if (input.pass.proceed()) pull.run() else PullOutcome.Running
            stop = noted(outcome, step, pull)
            if (outcome == PullOutcome.Pulled && pull.state == null) written += afterSave(step.decision.target)
            if (outcome is PullOutcome.Failed) noteBack(outcome.putBack)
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

    /** Notes how [step]'s [pull] went. Returns a stop for the whole run, or null. */
    private fun noted(
        outcome: PullOutcome,
        step: TwoWayStep,
        pull: Pull,
    ): BackupOutcome? =
        when (outcome) {
            PullOutcome.Pulled -> null.also { pulled++ }
            PullOutcome.Conflict -> null.also { conflicted(step.conflict(input.pass.run.pkg, pull.state, pull.local)) }
            PullOutcome.Running -> null.also { deferred += step.path }
            is PullOutcome.Failed, PullOutcome.Incomplete -> null
            is PullOutcome.NeedsProfile -> BackupOutcome.NeedsProfile(outcome.profiles)
            PullOutcome.SignedOut -> BackupOutcome.SignedOut
            is PullOutcome.Retry -> BackupOutcome.Retry(outcome.reason, step.path)
        }

    private fun conflicted(conflict: Conflict) {
        records.update { it.withConflict(conflict) }
    }
}
