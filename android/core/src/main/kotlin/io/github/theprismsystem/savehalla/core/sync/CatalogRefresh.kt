package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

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
    val began = times.read()
    if (now - began.catalogMs < maxAgeMs && covers(platforms)) return cached()
    return try {
        refresh(platforms).also { times.looked(began) { it.copy(catalogMs = now) } }
    } catch (e: RommException) {
        // With no copy for these platforms, every game would look missing from RomM and the run
        // would end as done. Failing lets it try again.
        if (!covers(needed)) throw e
        cached()
    }
}
