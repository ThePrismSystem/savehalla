package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.located
import io.github.theprismsystem.savehalla.core.backup.withConflict
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/** A save ([slot] null) or a state slot of the game at [path] that came down from RomM. */
internal data class PulledItem(
    val path: String,
    val slot: Int?,
)

/**
 * [pulled] holds each save or state that came down; [failed] the conflict keys of those that
 * didn't, whose answers wait for the next try; [stop] ends the run.
 */
internal class Pulls(
    val pulled: List<PulledItem> = emptyList(),
    val deferred: List<String> = emptyList(),
    val stop: BackupOutcome? = null,
    val failed: List<String> = emptyList(),
)

/**
 * Brings down what the steps want from RomM, unless the emulator is running; then it all waits.
 * The player can start it between pulls, so each pull asks again, and what's left waits too.
 */
internal class TwoWayPulls(
    private val twoWay: TwoWay,
    private val records: JsonFileStore<SyncRecords>,
    private val now: () -> Long,
) {
    suspend fun pull(
        input: TwoWayInput,
        steps: List<TwoWayStep>,
    ): Pulls {
        val wanted = steps.filter { it.pulls() }
        return if (wanted.isEmpty()) Pulls() else pullAll(input, wanted)
    }

    private suspend fun pullAll(
        input: TwoWayInput,
        wanted: List<TwoWayStep>,
    ): Pulls {
        val pulled = mutableListOf<PulledItem>()
        val failed = mutableListOf<String>()
        val deferred = mutableListOf<String>()
        var stop: BackupOutcome? = null
        val queue = wanted.iterator()
        while (stop == null && queue.hasNext()) {
            val step = queue.next()
            stop =
                try {
                    pullGame(input, step, pulled, failed to deferred)
                } catch (e: HelperGone) {
                    // No fault of the game's: the whole run goes again once the helper is back.
                    BackupOutcome.Retry(e.message.orEmpty(), step.path)
                }
            if (deferred.isNotEmpty()) queue.forEachRemaining { deferred += it.path }
        }
        return Pulls(deferred = deferred, pulled = pulled, stop = stop, failed = failed)
    }

    /** Pulls the game's save and states; a stop for the whole run, or null to go on. */
    private suspend fun pullGame(
        input: TwoWayInput,
        step: TwoWayStep,
        pulled: MutableList<PulledItem>,
        failedAndDeferred: Pair<MutableList<String>, MutableList<String>>,
    ): BackupOutcome? {
        val (failed, deferred) = failedAndDeferred
        val target = step.decision.target
        val remoteSave = step.decision.remoteSave
        val pulls =
            buildList<suspend () -> Pair<Int?, PullOutcome>> {
                if (step.save == SyncAction.DOWNLOAD && remoteSave != null) {
                    add {
                        val located = input.plan.located(step.path)
                        val overwrite = step.saveAnswer == Choice.KEEP_ROMM
                        null to twoWay.puller.pullSave(input.pass, target, remoteSave, located, overwrite)
                    }
                }
                step.states.filter { it.second == SyncAction.DOWNLOAD }.forEach { (state, _) ->
                    state.remote?.let { remote ->
                        add {
                            state.slot to twoWay.puller.pullState(input.pass, target, state.slot, state.path, remote)
                        }
                    }
                }
            }
        var stop: BackupOutcome? = null
        val queue = pulls.iterator()
        while (stop == null && deferred.isEmpty() && queue.hasNext()) {
            if (twoWay.running(input.pass.run.pkg)) {
                deferred += step.path
            } else {
                val (slot, outcome) = queue.next().invoke()
                stop = noted(outcome, input.pass.run.pkg, step, slot, pulled to failed)
            }
        }
        return stop
    }

    /** Notes how the pull of [step]'s save ([slot] null) or state went; a stop for the whole run, or null. */
    private fun noted(
        outcome: PullOutcome,
        pkg: String,
        step: TwoWayStep,
        slot: Int?,
        into: Pair<MutableList<PulledItem>, MutableList<String>>,
    ): BackupOutcome? {
        val (pulled, failed) = into
        return when (outcome) {
            PullOutcome.Pulled -> null.also { pulled += PulledItem(step.path, slot) }
            PullOutcome.Conflict -> null.also { conflicted(step.conflict(pkg, slot, now())) }
            is PullOutcome.Failed -> null.also { failed += Conflicts.key(pkg, step.path, slot) }
            PullOutcome.SignedOut -> BackupOutcome.SignedOut
            is PullOutcome.Retry -> BackupOutcome.Retry(outcome.reason, step.path)
        }
    }

    private fun conflicted(conflict: Conflict) {
        records.update { it.withConflict(conflict) }
    }
}
