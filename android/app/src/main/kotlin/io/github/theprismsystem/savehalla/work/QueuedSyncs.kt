package io.github.theprismsystem.savehalla.work

import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.setup.SyncPhase
import io.github.theprismsystem.savehalla.core.sync.SkipReason
import io.github.theprismsystem.savehalla.core.sync.SyncResult

/**
 * The sync jobs still to run: waiting for a connection, for their next try, or behind another of their
 * emulator's. A job that has never run counts too, as when a game was closed offline.
 */
internal fun List<WorkInfo>.queued(): List<WorkInfo> =
    filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }

/** The emulator packages whose sync runs, or has not been tried yet. One that waits to try again is not here. */
internal fun List<WorkInfo>.untriedPackages(): Set<String> =
    (filter { it.state == WorkInfo.State.RUNNING } + queued().filter { it.runAttemptCount == 0 })
        .flatMap(::packagesOf)
        .toSet()

/** Where the first sync of [pkg] is, by these jobs and by whether it [failed]. */
internal fun List<WorkInfo>.phaseOf(
    pkg: String,
    failed: Boolean,
): SyncPhase {
    val own = filter { pkg in packagesOf(it) }
    return when {
        own.any { it.state == WorkInfo.State.RUNNING } -> SyncPhase.RUNNING
        own.isEmpty() || pkg in own.untriedPackages() -> SyncPhase.WAITING
        // A job fails only when it couldn't even note why.
        failed || own.any { it.state == WorkInfo.State.FAILED } -> SyncPhase.PROBLEM
        own.queued().isNotEmpty() -> SyncPhase.LATER
        else -> SyncPhase.DONE
    }
}

/** The emulator packages the [queued] jobs are for. */
internal fun List<WorkInfo>.queuedPackages(): Set<String> = queued().flatMap(::packagesOf).toSet()

/**
 * Whether this job waits for its next try. Versions up to beta.1 asked for a network with internet, so one of theirs
 * can wait for good at home with only RomM in reach.
 */
private fun WorkInfo.isHeldBack(): Boolean =
    state == WorkInfo.State.ENQUEUED &&
        (runAttemptCount > 0 || constraints.requiredNetworkType != NetworkType.NOT_REQUIRED)

/**
 * The emulator packages with a job that is held back, and the marks of a job that does the work of all theirs still to
 * run: none when one of them is no check.
 */
internal fun List<WorkInfo>.heldBack(): Map<String, Set<String>> =
    filterNot { it.state.isFinished }
        .flatMap { job -> packagesOf(job).map { it to job } }
        .groupBy({ it.first }, { it.second })
        .filterValues { jobs -> jobs.any { it.isHeldBack() } }
        .mapValues { (_, jobs) ->
            if (jobs.all { CHECK_TAG in it.tags }) jobs.flatMap { it.tags }.toSet() intersect MARKS else emptySet()
        }

/** Whether a job with these [tags] that ended so has to run again, as the emulator was open. */
internal fun SyncResult.isForLater(tags: Set<String>): Boolean =
    UNTIL_CLOSED_TAG in tags && this is SyncResult.Skipped && reason == SkipReason.RUNNING

/**
 * How a new job joins these, its unique work's. One that is held back would hold it back for up
 * to 5 hours too, so the new job takes its place. Any other finishes first. A [check] skips an emulator that
 * runs, so in that place it could drop an upload. It leaves the waiting one there and isn't queued. A [catchUp],
 * for what happened before the helper started, isn't needed while any other is still to finish.
 */
internal fun List<WorkInfo>.joinPolicy(
    check: Boolean,
    catchUp: Boolean = false,
): ExistingWorkPolicy =
    when {
        catchUp && any { !it.state.isFinished } -> ExistingWorkPolicy.KEEP
        none { it.isHeldBack() } -> ExistingWorkPolicy.APPEND_OR_REPLACE
        check -> ExistingWorkPolicy.KEEP
        else -> ExistingWorkPolicy.REPLACE
    }

/** Queues [request] under [name] behind what runs or waits there, as [joinPolicy] says. */
@DeviceOnly
internal fun WorkManager.join(
    name: String,
    request: OneTimeWorkRequest,
    check: Boolean = false,
    catchUp: Boolean = false,
) {
    val existing = getWorkInfosForUniqueWork(name)
    // On WorkManager's own thread, so the caller's needn't wait for its database.
    existing.addListener({ enqueueUniqueWork(name, existing.get().joinPolicy(check, catchUp), request) }, Runnable::run)
}

/** The emulator packages a sync run's tags name. */
internal fun packagesOf(info: WorkInfo): List<String> =
    info.tags.filter { it.startsWith(SYNC_TAG) }.map { it.removePrefix(SYNC_TAG) }

/** Starts the tag that names a sync job's emulator package. */
internal const val SYNC_TAG = "sync:"

/** Marks a sync job that skips an emulator which runs. */
internal const val CHECK_TAG = "sync-check"

/** Marks a check that tries again until the emulator is closed, as its first sync. */
internal const val UNTIL_CLOSED_TAG = "sync-until-closed"

private val MARKS = setOf(CHECK_TAG, UNTIL_CLOSED_TAG)
