package io.github.theprismsystem.savehalla.work

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.DeviceOnly

/**
 * The sync jobs still to run: waiting for a connection, for their next try, or behind another of their
 * emulator's. A job that has never run counts too, as when a game was closed offline.
 */
internal fun List<WorkInfo>.queued(): List<WorkInfo> =
    filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }

/** The emulator packages the [queued] jobs are for. */
internal fun List<WorkInfo>.queuedPackages(): Set<String> = queued().flatMap(::packagesOf).toSet()

/**
 * How a new job joins these, its unique work's. One waiting to try again would hold it back for up to 5
 * hours, so the new job takes its place; any other finishes first.
 */
internal fun List<WorkInfo>.joinPolicy(): ExistingWorkPolicy =
    if (any { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0 }) {
        ExistingWorkPolicy.REPLACE
    } else {
        ExistingWorkPolicy.APPEND_OR_REPLACE
    }

/** Queues [request] under [name] behind what runs or waits there, as [joinPolicy] says. */
@DeviceOnly
internal fun WorkManager.join(
    name: String,
    request: OneTimeWorkRequest,
) {
    val existing = getWorkInfosForUniqueWork(name)
    // On WorkManager's own thread, so the caller's needn't wait for its database.
    existing.addListener({ enqueueUniqueWork(name, existing.get().joinPolicy(), request) }, Runnable::run)
}

/** The emulator packages a sync run's tags name. */
internal fun packagesOf(info: WorkInfo): List<String> =
    info.tags.filter { it.startsWith(SYNC_TAG) }.map { it.removePrefix(SYNC_TAG) }

/** Starts the tag that names a sync job's emulator package. */
internal const val SYNC_TAG = "sync:"
