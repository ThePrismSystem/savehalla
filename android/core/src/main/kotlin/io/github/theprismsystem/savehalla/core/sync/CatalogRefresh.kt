package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * RomM's games for [platforms]: read again when the last read is [maxAgeMs] old or wasn't for all of
 * them, so a newly watched emulator's games match the same day. Otherwise, and whenever RomM can't
 * be reached, the copy from the last read.
 */
suspend fun CatalogSync.upToDate(
    platforms: Set<String>,
    times: JsonFileStore<RefreshTimes>,
    now: Long,
    maxAgeMs: Long,
): RommCatalog {
    if (now - times.read().catalogMs < maxAgeMs && covers(platforms)) return cached()
    return try {
        refresh(platforms).also { times.update { it.copy(catalogMs = now) } }
    } catch (_: RommException) {
        cached()
    }
}
