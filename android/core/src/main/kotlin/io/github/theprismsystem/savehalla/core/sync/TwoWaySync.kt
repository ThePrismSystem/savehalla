package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.StateTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.packageOfKey
import io.github.theprismsystem.savehalla.core.backup.pathOfKey
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/** What two-way sync needs besides the backup: RomM's lists, pulls, and which emulators run now. */
class TwoWay(
    val source: SaveSource,
    val puller: PullRunner,
    val running: suspend (String) -> Boolean,
)

/**
 * One emulator's run as [EmulatorSync] found it: [located] are each game's save files and [plan]
 * the backup plan over [snapshot]. [rescan] walks the save root and plans again after pulls.
 */
class TwoWayInput(
    val pass: PullPass,
    val targets: List<GameTarget>,
    val located: Map<String, List<String>>,
    val plan: BackupPlan,
    val snapshot: SaveSnapshot,
    val rescan: suspend () -> Pair<SaveSnapshot, BackupPlan>,
)

/**
 * [deferred] are the games whose newer copy in RomM waits for the emulator to close; [fallback] says
 * why only a backup ran, when RomM wouldn't list its saves.
 */
data class TwoWayResult(
    val outcome: BackupOutcome,
    val pulled: Int = 0,
    val deferred: List<String> = emptyList(),
    val fallback: String? = null,
)

/**
 * Syncs one emulator's games both ways: lists RomM's shared slot and states for them, decides each
 * with the player's answers where there are any, notes conflicts, uploads, then pulls unless the
 * emulator is running. An answer is used up once the run that acted on it finishes.
 */
class TwoWaySync(
    private val records: JsonFileStore<SyncRecords>,
    private val twoWay: TwoWay,
    private val now: () -> Long,
) {
    suspend fun run(
        input: TwoWayInput,
        runner: BackupRunner,
        deviceId: String,
    ): TwoWayResult {
        val remote =
            runCatching { listed(input, deviceId) }.getOrElse { e ->
                if (e !is RommException) throw e
                return when {
                    e is RommException.Unauthorized -> TwoWayResult(BackupOutcome.SignedOut)
                    e.retryable -> TwoWayResult(BackupOutcome.Retry(e.message.orEmpty()))
                    // Asking again would get the same answer, so back up as one-way sync would meanwhile.
                    else -> TwoWayResult(runner.run(input.pass.run, input.plan), fallback = fallbackOf(e))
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
        return RemoteView.of(saves, twoWay.source.states(ids), input.pass.run.definition.layout)
    }

    private suspend fun synced(
        input: TwoWayInput,
        runner: BackupRunner,
        deviceId: String,
        remote: RemoteView,
    ): TwoWayResult {
        val answers = records.read().answers
        val steps =
            TwoWayPlanner(input.pass.run.definition, deviceId)
                .decide(input.targets, input.plan, records.read().forPackage(input.pass.run.pkg), remote)
                .map { TwoWayStep.of(it, answers, input.pass.run.pkg) }
        noteConflicts(input, steps)
        val outcome = runner.run(input.pass.run, uploads(input, steps))
        refusedFromRomm(input.pass.run.pkg, remote)
        val pulls =
            if (outcome is BackupOutcome.Done) {
                TwoWayPulls(twoWay, records, now).pull(input, steps)
            } else {
                Pulls(stop = outcome)
            }
        if (pulls.pulled.isNotEmpty()) refresh(input, pulls.pulled)
        useAnswers(input.pass.run.pkg, steps, pulls)
        return TwoWayResult(pulls.stop ?: outcome, pulls.pulled.size, pulls.deferred.distinct())
    }

    /** Replaces this emulator's conflicts for these games with the ones found now; other conflicts stay. */
    private fun noteConflicts(
        input: TwoWayInput,
        steps: List<TwoWayStep>,
    ) {
        val pkg = input.pass.run.pkg
        val paths = input.targets.map { it.game.path }.toSet()
        val found =
            steps
                .flatMap { step ->
                    val save =
                        if (step.save == SyncAction.CONFLICT) {
                            val changed =
                                input.plan.entries[step.path]
                                    ?.values
                                    ?.maxOfOrNull { it.mtimeMs }
                            listOf(step.conflict(pkg, null, changed))
                        } else {
                            emptyList()
                        }
                    save +
                        step.states.filter { it.second == SyncAction.CONFLICT }.map { (state, _) ->
                            step.conflict(pkg, state.slot, input.snapshot.entries[state.path]?.mtimeMs)
                        }
                }.associateBy { it.key }
        records.update { all ->
            all.copy(conflicts = all.conflicts.filterValues { it.pkg != pkg || it.path !in paths } + found)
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
                        val refused = conflict.pkg == pkg && conflict.slot == null && conflict.remoteId == null
                        if (refused && save != null) {
                            conflict.withRemote(save.id, save.updatedAt, save.originDeviceId, save.originDeviceName)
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
        return input.plan.copy(
            collect = up,
            states = states,
            // Also the plan's own: a save matched to another ROM, which sigil sees as unchanged.
            force = up.map { it.game.path }.filter { it !in changed || it in input.plan.force }.toSet(),
            overwrite = steps.filter { it.saveAnswer == Choice.KEEP_DEVICE }.map { it.path }.toSet(),
        )
    }

    /** The plan's state to upload, or for an unchanged one RomM lacks, one made from the record. */
    private fun stateTarget(
        input: TwoWayInput,
        target: GameTarget,
        state: StateDecision,
    ): StateTarget? {
        val planned = input.plan.states.firstOrNull { it.target.game.path == target.game.path && it.slot == state.slot }
        val sha =
            records
                .read()
                .game(input.pass.run.pkg, target.game.path)
                ?.stateHashes
                ?.get(state.slot)
        val entry = input.snapshot.entries[state.path]
        val unchanged =
            if (sha != null && entry != null) StateTarget(target, state.slot, state.path, sha, entry) else null
        return planned ?: unchanged
    }

    /**
     * Records the files that were pulled as they are now, so the next run sees them unchanged. The
     * rest of each game's record stays, so a change here that didn't go up still goes up next time.
     */
    private suspend fun refresh(
        input: TwoWayInput,
        pulled: List<PulledItem>,
    ) {
        val (snapshot, plan) = input.rescan()
        val byPath = pulled.groupBy({ it.path }, { it.slot })
        val targets = input.targets.associateBy { it.game.path }
        records.update { all ->
            all.copy(
                games =
                    all.games.mapValues { (key, record) ->
                        val path = pathOfKey(key)
                        val slots = byPath[path]
                        val target = targets[path]
                        if (packageOfKey(key) != input.pass.run.pkg || slots == null || target == null) {
                            record
                        } else {
                            record.copy(snapshot = refreshed(input, record.snapshot, target, slots, snapshot to plan))
                        }
                    },
            )
        }
    }

    /** [old] with the pulled save's files ([slots] holds null) and the pulled state slots' files as they are now. */
    private fun refreshed(
        input: TwoWayInput,
        old: Map<String, FileEntry>,
        target: GameTarget,
        slots: List<Int?>,
        now: Pair<SaveSnapshot, BackupPlan>,
    ): Map<String, FileEntry> {
        val (snapshot, plan) = now
        val path = target.game.path
        val savePulled = null in slots
        val definition = input.pass.run.definition
        val kept =
            old.filterKeys { file ->
                val slot = definition.stateSlot(file.substringAfterLast('/'), target, file.substringBeforeLast('/', ""))
                if (slot == null) !savePulled else slot.second !in slots
            }
        val save = if (savePulled) plan.entries[path].orEmpty() else emptyMap()
        val states =
            plan.stateFiles[path]
                .orEmpty()
                .filterKeys { it in slots }
                .values
                .mapNotNull { file -> snapshot.entries[file]?.let { file to it } }
        return kept + save + states
    }

    private fun useAnswers(
        pkg: String,
        steps: List<TwoWayStep>,
        pulls: Pulls,
    ) {
        // A pull that came down used its answer, even when the run then stopped or the rest waits:
        // kept, it would bring RomM's copy down again over whatever the player saves next.
        val pulled = pulls.pulled.map { Conflicts.key(pkg, it.path, it.slot) }
        val rest =
            if (pulls.stop == null) {
                steps.filter { it.path !in pulls.deferred }.flatMap { it.answered } - pulls.failed.toSet()
            } else {
                emptyList()
            }
        val used = (pulled + rest).toSet()
        if (used.isNotEmpty()) records.update { it.copy(answers = it.answers - used) }
    }
}

/** Why a run backed up only: RomM answered, but wouldn't list its saves. */
private fun fallbackOf(e: RommException) =
    "Two-way sync is paused because RomM wouldn't list its saves (${e.message}). Backups still go up."
