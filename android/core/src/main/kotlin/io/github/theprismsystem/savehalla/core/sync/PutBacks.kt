package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.packageOfKey
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File
import java.io.IOException

/** Writes safety copies back after a restore that stopped partway: at once, or on the emulator's next run. */
class PutBacks(
    private val safety: SafetyCopies,
    private val records: JsonFileStore<SyncRecords>,
) {
    /** Writes [kept] back where it came from; false when that failed too. */
    suspend fun write(
        kept: File,
        access: SaveRootAccess,
    ): Boolean =
        try {
            safety.putBack(kept) { path, from -> access.write(path, from) }
            true
        } catch (_: IOException) {
            false
        }

    /** Writes back [pkg]'s safety copies that couldn't go back when their restore stopped. */
    suspend fun pending(
        pkg: String,
        access: SaveRootAccess,
    ) {
        records
            .read()
            .games
            .filter { (key, record) -> packageOfKey(key) == pkg && record.pendingPutBack != null }
            .forEach { (key, record) ->
                if (write(File(checkNotNull(record.pendingPutBack)), access)) {
                    records.update { all ->
                        val now = all.games[key] ?: record
                        all.copy(games = all.games + (key to now.copy(pendingPutBack = null, lastError = null)))
                    }
                }
            }
    }
}
