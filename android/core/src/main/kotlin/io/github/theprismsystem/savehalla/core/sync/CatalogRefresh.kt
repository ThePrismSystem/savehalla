package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

private const val SHORT_LIST_MS = 60L * 60 * 1000

/**
 * RomM's games for [platforms]. They are read again when the last read is [maxAgeMs] old or wasn't
 * for all of them. So a newly watched emulator's games match the same day. Otherwise, and when RomM
 * can't be reached, this is the copy from the last read. With no copy for the [needed] ones, it is
 * RomM's error.
 */
suspend fun CatalogSync.upToDate(
    platforms: Set<String>,
    times: JsonFileStore<RefreshTimes>,
    now: Long,
    maxAgeMs: Long,
    needed: Set<String> = platforms,
): RommCatalog {
    val isCurrent = { !times.read().catalogMs.isOver(maxAgeMs, now) && covers(platforms) }
    if (isCurrent()) return cached()
    val failedBefore = reads.failure
    return reads.alone {
        try {
            // One that wants the list afresh asks RomM itself.
            if (maxAgeMs > 0) reads.failure?.takeIf { it !== failedBefore }?.let { throw it }
            // Another sync can have read them while this one waited.
            if (!isCurrent()) {
                val began = times.read()
                refresh(platforms, resume = maxAgeMs > 0)
                // A list that came short counts as read only for an hour. Reading it at each sync could take minutes.
                val readAt = if (reads.isShort) now - (maxAgeMs - SHORT_LIST_MS).coerceAtLeast(0) else now
                reads.isShort = false
                times.looked(began) { it.copy(catalogMs = readAt) }
                reads.failure = null
            }
        } catch (e: RommException) {
            reads.failure = e
            // With no copy for these platforms, every game would look missing from RomM and the run
            // would end as done. Failing lets it try again.
            if (!covers(needed)) throw e
        }
        cached()
    }
}
