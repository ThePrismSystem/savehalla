package io.github.theprismsystem.savehalla.work

import androidx.work.WorkInfo

/**
 * The sync jobs still to run: waiting for a connection, for their next try, or behind another of their
 * emulator's. A job that has never run counts too, as when a game was closed offline.
 */
internal fun List<WorkInfo>.queued(): List<WorkInfo> =
    filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }

/** The emulator packages the [queued] jobs are for. */
internal fun List<WorkInfo>.queuedPackages(): Set<String> = queued().flatMap(::packagesOf).toSet()

/** The emulator packages a sync run's tags name. */
internal fun packagesOf(info: WorkInfo): List<String> =
    info.tags.filter { it.startsWith(SYNC_TAG) }.map { it.removePrefix(SYNC_TAG) }

/** Starts the tag that names a sync job's emulator package. */
internal const val SYNC_TAG = "sync:"
