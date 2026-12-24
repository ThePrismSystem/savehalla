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

/** [deferred] are the games whose newer copy in RomM waits for the emulator to close. */
data class TwoWayResult(
    val outcome: BackupOutcome,
    val pulled: Int = 0,
    val deferred: List<String> = emptyList(),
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
        val (remote, stop) = listed(input)
        return if (remote == null) TwoWayResult(checkNotNull(stop)) else synced(input, runner, deviceId, remote)
    }

    /** RomM's shared slot and states for the run's games, or what stops the run when RomM can't say. */
    private suspend fun listed(input: TwoWayInput): Pair<RemoteView?, BackupOutcome?> {
        val ids = input.targets.map { it.romId }.distinct()
        return try {
            val saves = twoWay.source.saves(ids, Settings.SHARED_SLOT)
            RemoteView.of(saves, twoWay.source.states(ids), input.pass.run.definition.layout) to null
        } catch (_: RommException.Unauthorized) {
            null to BackupOutcome.SignedOut
        } catch (e: RommException) {
            null to BackupOutcome.Retry(e.message.orEmpty())
        }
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
        if (pulls.pulled.isNotEmpty()) refresh(input, pulls.pulled.toSet())
        if (pulls.stop == null) useAnswers(steps, pulls.deferred)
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
                            conflict.withRemote(save.id, save.updatedAt, save.originDeviceId)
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
            force = up.map { it.game.path }.filter { it !in changed }.toSet(),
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

    /** Records the files of the games that were pulled as they are now, so the next run sees them unchanged. */
    private suspend fun refresh(
        input: TwoWayInput,
        pulled: Set<String>,
    ) {
        val (snapshot, plan) = input.rescan()
        records.update { all ->
            all.copy(
                games =
                    all.games.mapValues { (key, record) ->
                        val path = pathOfKey(key)
                        if (packageOfKey(key) != input.pass.run.pkg || path !in pulled) {
                            record
                        } else {
                            val states =
                                plan.stateFiles[path].orEmpty().values.mapNotNull { file ->
                                    snapshot.entries[file]?.let { file to it }
                                }
                            record.copy(snapshot = plan.entries[path].orEmpty() + states)
                        }
                    },
            )
        }
    }

    private fun useAnswers(
        steps: List<TwoWayStep>,
        deferred: List<String>,
    ) {
        val used = steps.filter { it.path !in deferred }.flatMap { it.answered }
        if (used.isNotEmpty()) records.update { it.copy(answers = it.answers - used.toSet()) }
    }
}
