package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.LocalSave
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.StateTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.hashOf
import io.github.theprismsystem.savehalla.core.backup.stateSlotAt
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.layoutsByRom
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * What two-way sync needs besides the backup: RomM's lists, pulls, and which emulators run now. It asks [running]
 * only right before it writes.
 */
class TwoWay(
    val source: SaveSource,
    val puller: PullRunner,
    val running: suspend (String) -> Boolean,
) {
    /** RomM's lists as [run] sees them. */
    internal fun viewFor(
        run: EmulatorRun,
        targets: List<GameTarget>,
    ): (List<RommSave>, List<RommState>) -> RemoteView {
        val definition = run.definition
        val layouts = puller.settings().layoutsByRom(targets, definition.layout)
        return { saves, states ->
            RemoteView.of(saves, states, definition.layout, definition.usableMakers(run.pkg), layouts)
        }
    }

    internal fun lastLook(
        run: EmulatorRun,
        targets: List<GameTarget>,
        deviceId: String,
        listed: RemoteView? = null,
    ) = LastLook(source, deviceId, listed, viewFor(run, targets))
}

/**
 * One emulator's run as [EmulatorSync] found it: [plan] is the backup plan over [snapshot], with each
 * game's save files. [rescan] walks the save root and plans again after pulls.
 */
class TwoWayInput(
    val pass: PullPass,
    val targets: List<GameTarget>,
    val plan: BackupPlan,
    val snapshot: SaveSnapshot,
    val rescan: suspend () -> Pair<SaveSnapshot, BackupPlan>,
) {
    /** The state's file as the snapshot has it, by path. Empty when it isn't on the device. */
    fun stateEntry(state: StateDecision): Map<String, FileEntry> =
        snapshot.entries[state.path]?.let { mapOf(state.path to it) }.orEmpty()

    fun saveEntries(target: GameTarget): Map<String, FileEntry> = plan.entries[target.game.path].orEmpty()
}

/**
 * [deferred] are the games whose newer copy in RomM waits for the emulator to close. [fallback]
 * says why only a backup ran, when RomM wouldn't list its saves.
 */
data class TwoWayResult(
    val outcome: BackupOutcome,
    val pulled: Int = 0,
    val deferred: List<String> = emptyList(),
    val fallback: String? = null,
)

/**
 * Syncs one emulator's games both ways:
 * 1. It lists RomM's shared slot and states for them.
 * 2. It decides each game, with the player's answers where there are any, and notes conflicts.
 * 3. It uploads.
 * 4. It pulls, unless the emulator is running.
 *
 * An answer counts only for the copies it was given about. The upload or pull that carries it out
 * uses it up.
 */
class TwoWaySync(
    private val records: JsonFileStore<SyncRecords>,
    private val twoWay: TwoWay,
    /** Whether RomM's games with these IDs are still the ones that this run matched. */
    private val sameGames: suspend (Set<Int>) -> Boolean = { true },
) {
    suspend fun run(
        input: TwoWayInput,
        runner: BackupRunner,
        deviceId: String,
    ): TwoWayResult {
        // Before RomM is asked: a save that is missing while RomM is out of reach is missing all the same.
        records.noteMissing(input.pass.run.pkg, input.targets, input.plan)
        val remote =
            runCatching { listed(input, deviceId) }.getOrElse { e ->
                if (e !is RommException) throw e
                return when {
                    e is RommException.Unauthorized -> TwoWayResult(BackupOutcome.SignedOut)
                    e.retryable -> TwoWayResult(BackupOutcome.Retry(e.message.orEmpty()))
                    // Asking again would get the same answer, so back up as one-way sync would meanwhile.
                    else -> {
                        val run = input.pass.run
                        TwoWayResult(
                            runner.run(run, input.plan.unweighed(run, input.targets, records.read())),
                            fallback = fallbackOf(e),
                        )
                    }
                }
            }
        return synced(input, runner, deviceId, remote)
    }

    /** RomM's shared slot and states for the run's games. */
    private suspend fun listed(
        input: TwoWayInput,
        deviceId: String,
    ): RemoteView {
        val ids = input.targets.map { it.romId }.distinct()
        val saves = twoWay.source.saves(ids, Settings.SHARED_SLOT, deviceId)
        val states = twoWay.source.states(ids)
        return twoWay.viewFor(input.pass.run, input.targets)(saves, states)
    }

    private suspend fun synced(
        input: TwoWayInput,
        runner: BackupRunner,
        deviceId: String,
        remote: RemoteView,
    ): TwoWayResult {
        val pkg = input.pass.run.pkg
        val known = records.read()
        val games = known.forPackage(pkg)
        val common = CommonSaves(input.targets, remote)
        val steps =
            TwoWayPlanner(input.pass.run, deviceId)
                .decide(input.targets, input.plan, games, remote)
                .map { decision ->
                    TwoWayStep.of(decision, known.answers, pkg) { state ->
                        if (state == null) input.saveEntries(decision.target) else input.stateEntry(state)
                    }
                }.map { withoutSame(input, runner, deviceId, it) }
                .map { runner.withoutBlank(input, common, it) }
                .let { found ->
                    val blank = found.filter { it.isBlank }.map { it.path }.toSet()
                    CommonSteps(common, input, records.read().forPackage(pkg), blank).settle(found) {
                        runner.hashOf(input.pass.run, it)
                    }
                }
        requireSameGames(steps, games, remote, sameGames)
        records.noteInSync(input, steps)
        noteConflicts(input, runner, steps)
        val uploads = uploads(input, steps)
        val look = twoWay.lastLook(input.pass.run, input.targets, deviceId, remote)
        val first = runner.run(input.pass.run, uploads, look)
        val outcome = afterRefusals(input, runner, deviceId, Sent(uploads, remote, first, look))
        twoWay.source.noteKept(records.read(), pkg, deviceId, steps)
        val pulls =
            if (outcome is BackupOutcome.Done) {
                val questions =
                    PullQuestions(common) { target, files -> runner.changedAtMs(input.pass.run, target, files) }
                TwoWayPulls(twoWay, records, input, questions) { recordPulled(input, it) }
                    .pull(steps.restoring(outcome.undone))
            } else {
                Pulls(stop = outcome)
            }
        return TwoWayResult(pulls.stop ?: outcome, pulls.pulled, pulls.deferred.distinct())
    }

    /** What the uploads of [plan], decided over [remote], came to. */
    private class Sent(
        val plan: BackupPlan,
        val remote: RemoteView,
        val outcome: BackupOutcome,
        val look: LastLook,
    )

    /**
     * RomM refuses an upload when the slot's newest save is one this device doesn't have, whichever
     * emulator made it. This lists the slot again for the saves RomM refused. If this emulator has no
     * newer save there, the save goes up again, over the other one. If it has, the player decides.
     */
    private suspend fun afterRefusals(
        input: TwoWayInput,
        runner: BackupRunner,
        deviceId: String,
        sent: Sent,
    ): BackupOutcome {
        val pkg = input.pass.run.pkg
        val waiting = records.read().conflicts
        val refused =
            sent.plan.collect.filter { target ->
                waiting[ConflictKey(GameKey(pkg, target.game.path))]?.rommSideKnown == false
            }
        val done = sent.outcome as? BackupOutcome.Done
        if (refused.isEmpty() || done == null) return sent.outcome
        // When RomM can't be asked now, the next sync asks with what it finds then.
        val latest =
            try {
                listed(input, deviceId)
            } catch (_: RommException) {
                null
            }
        val again = refused.filter { latest != null && latest.newest(it) == sent.remote.newest(it) }
        val outcome =
            if (again.isEmpty()) done else done.and(runner.run(input.pass.run, sent.plan.over(again), sent.look))
        refusedFromRomm(pkg, latest ?: sent.remote)
        return outcome
    }

    /**
     * [step], with nothing to ask about a save or state that turns out the same on both sides, as
     * after a reinstall. Until it's read, one without a record only looks changed. So does one on a card where another
     * game saved. If the files turn out to hold no save, such as a blank memory card, RomM's comes down.
     */
    private suspend fun withoutSame(
        input: TwoWayInput,
        runner: BackupRunner,
        deviceId: String,
        step: TwoWayStep,
    ): TwoWayStep {
        val remote = step.decision.remoteSave?.takeIf { step.save == SyncAction.CONFLICT }
        val compared = remote?.let { runner.compare(input.pass.run, input.plan, step.decision.target, it) }
        if (remote != null && compared == LocalSave.SAME) twoWay.source.noteHad(remote, deviceId)
        val states =
            step.states.map { (state, action) ->
                val theirs = state.remote?.takeIf { action == SyncAction.CONFLICT }
                val ours = theirs?.let { stateTarget(input, step.decision.target, state) }
                val sameState = ours != null && runner.recordIfSameState(input.pass.run, ours, theirs)
                state to if (sameState) SyncAction.NOTHING else action
            }
        return when (compared) {
            LocalSave.SAME -> step.copy(save = SyncAction.NOTHING, states = states)
            LocalSave.AS_SYNCED -> step.copy(save = SyncAction.DOWNLOAD, states = states)
            LocalSave.NO_SAVE -> step.copy(states = states).blank()
            LocalSave.UNREAD -> step.copy(states = states, isUnread = true)
            LocalSave.OTHER -> step.copy(states = states, isUnread = false)
            null -> step.copy(states = states)
        }
    }

    /**
     * Replaces this emulator's conflicts for these games with the ones found now, and drops the
     * answers that count no longer. Other conflicts stay.
     */
    private fun noteConflicts(
        input: TwoWayInput,
        runner: BackupRunner,
        steps: List<TwoWayStep>,
    ) {
        val pkg = input.pass.run.pkg
        val paths = input.targets.map { it.game.path }.toSet()
        val found =
            steps
                .flatMap { step ->
                    val save =
                        if (step.save == SyncAction.CONFLICT) {
                            val files = input.saveEntries(step.decision.target)
                            val changedAt = runner.changedAtMs(input.pass.run, step.decision.target, files)
                            listOf(step.conflict(pkg, null, files, changedAt))
                        } else {
                            emptyList()
                        }
                    save +
                        step.states.filter { it.second == SyncAction.CONFLICT }.map { (state, _) ->
                            step.conflict(pkg, state, input.stateEntry(state))
                        }
                }.associateBy { it.key }
        val stale = steps.flatMap { it.stale }.toSet()
        records.update { all ->
            all.copy(
                conflicts = all.conflicts.filterValues { it.pkg != pkg || it.path !in paths } + found,
                answers = all.answers - stale,
            )
        }
    }

    /** Gives the saves RomM refused (a 409 knows nothing of RomM's copy) the details of RomM's newest save. */
    private fun refusedFromRomm(
        pkg: String,
        remote: RemoteView,
    ) {
        records.update { all ->
            all.copy(
                conflicts =
                    all.conflicts.mapValues { (_, conflict) ->
                        val save = remote.saves[conflict.romId]
                        val refused = conflict.pkg == pkg && conflict.statePath == null && !conflict.rommSideKnown
                        if (refused && save != null) {
                            conflict.withRemote(save)
                        } else {
                            conflict
                        }
                    },
            )
        }
    }

    /** The backup plan cut down to what goes up, with saves RomM lacks forced up even when sigil sees no change. */
    private fun uploads(
        input: TwoWayInput,
        steps: List<TwoWayStep>,
    ): BackupPlan {
        val up = steps.filter { it.save == SyncAction.UPLOAD }.map { it.decision.target }
        val changed =
            input.plan.collect
                .map { it.game.path }
                .toSet()
        val states =
            steps.flatMap { step ->
                step.states
                    .filter { it.second == SyncAction.UPLOAD }
                    .mapNotNull { (state, _) -> stateTarget(input, step.decision.target, state) }
            }
        val kept = steps.filter { it.saveAnswer == Choice.KEEP_DEVICE }.map { it.path }.toSet()
        return input.plan.copy(
            collect = up,
            states = states,
            // Also the plan's own: a save matched to another ROM, which sigil sees as unchanged.
            force = up.map { it.game.path }.filter { it !in changed || it in input.plan.force || it in kept }.toSet(),
            overwrite = kept,
            inRomm = steps.filter { it.decision.remoteSave != null }.map { it.path }.toSet(),
        )
    }

    /** The plan's state to upload, or for an unchanged one RomM lacks, one made from the record. */
    private fun stateTarget(
        input: TwoWayInput,
        target: GameTarget,
        state: StateDecision,
    ): StateTarget? {
        val planned = input.plan.states.firstOrNull { it.target.game.path == target.game.path && it.path == state.path }
        val sha =
            records
                .read()
                .game(input.pass.run.pkg, target.game.path)
                ?.states
                ?.get(state.path)
                ?.sha256
        val entry = input.snapshot.entries[state.path]
        val unchanged =
            if (sha != null && entry != null) StateTarget(target, state.slot, state.path, sha, entry) else null
        return planned ?: unchanged
    }

    /**
     * Records the files of a save that was just pulled, so the next run sees them unchanged. Done right
     * after each one: a save made while the rest comes down must not be recorded as pulled. Nor one of an
     * emulator that runs by now: without a record of its files, the save counts as changed. The state
     * files' records stay, so a change to one still goes up.
     */
    private suspend fun recordPulled(
        input: TwoWayInput,
        target: GameTarget,
    ): Map<String, FileEntry> {
        val run = input.pass.run
        val (_, plan) = input.rescan()
        val files = plan.entries[target.game.path].orEmpty()
        // An emulator that started meanwhile can have saved before the look. The next sync then reads the save.
        val isPulled = input.pass.proceed()
        records.update { all ->
            all.withGame(target.game.path, target.romId, run.pkg) { record ->
                val states =
                    record.snapshot.filterKeys { run.definition.stateSlotAt(it, target) != null }
                record.copy(
                    snapshot = if (isPulled) states + files else states,
                    saveFolders = run.foldersOf(target, files.keys),
                )
            }
        }
        return files
    }
}

/**
 * Tells RomM of the saves that the player kept this device's over, when [now] says that it went up. They saw both, so
 * it counts as later than the other, and no device with that one needs to ask again.
 */
private suspend fun SaveSource.noteKept(
    now: SyncRecords,
    pkg: String,
    deviceId: String,
    steps: List<TwoWayStep>,
) = steps
    .filter { it.saveAnswer == Choice.KEEP_DEVICE }
    .filter { ConflictKey(GameKey(pkg, it.path)).let { key -> key !in now.answers && key !in now.conflicts } }
    .mapNotNull { it.decision.remoteSave }
    .forEach { noteHad(it, deviceId) }

/**
 * [step], with RomM's save to come down when its changed files hold none. Only for a game that can share them with
 * another one: nothing is newer or older than no save. The upload finds that out for the others.
 */
private suspend fun BackupRunner.withoutBlank(
    input: TwoWayInput,
    common: CommonSaves,
    step: TwoWayStep,
): TwoWayStep {
    val target = step.decision.target
    val shares = common.sharing(target) { input.saveEntries(it).keys }.isNotEmpty()
    if (step.save != SyncAction.UPLOAD || !shares) return step
    return when (look.find(input.pass.run, input.plan, target)) {
        LocalSave.NO_SAVE -> step.blank()
        LocalSave.UNREAD -> step.copy(isUnread = true)
        else -> step
    }
}

/** These steps, with the save of each game in [undone] coming down again. */
private fun List<TwoWayStep>.restoring(undone: List<String>): List<TwoWayStep> =
    map { if (it.path in undone) it.copy(save = SyncAction.DOWNLOAD, again = true) else it }

/** Why a run backed up only: RomM answered, but wouldn't list its saves. */
private fun fallbackOf(e: RommException) =
    "Two-way sync is paused because RomM wouldn't list its saves (${e.message}). Backups still go up, " +
        "but save states wait."

private fun RemoteView.newest(target: GameTarget): Int? = saves[target.romId]?.id

/** This plan for the saves of [again] only, which replace RomM's newest. */
private fun BackupPlan.over(again: List<GameTarget>): BackupPlan {
    val paths = again.map { it.game.path }.toSet()
    return copy(
        collect = again,
        states = emptyList(),
        unreadable = emptyList(),
        force = force + paths,
        overwrite = overwrite + paths,
    )
}

/** These two runs over the same games as one. A run that didn't finish decides. */
private fun BackupOutcome.Done.and(next: BackupOutcome): BackupOutcome =
    if (next is BackupOutcome.Done) {
        BackupOutcome.Done(uploaded + next.uploaded, unchanged + next.unchanged, undone + next.undone)
    } else {
        next
    }
