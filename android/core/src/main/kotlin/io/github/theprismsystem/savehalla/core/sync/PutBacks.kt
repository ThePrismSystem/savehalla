package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.packageOfKey
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * Writes safety copies back after a restore that stopped partway: at once, or on the emulator's next
 * run, unless the player has saved over what the restore left by then.
 */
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

    /**
     * Notes in [kept] what the stopped restore left in each file, so the later put-back can tell
     * whether the player has saved since. Without the note, the put-back goes ahead.
     */
    suspend fun noteLeft(
        kept: File,
        access: SaveRootAccess,
    ) {
        try {
            val left = safety.origins(kept).associateWith { if (access.exists(it)) access.sha256(it) else null }
            File(kept, LEFT).writeText(JSON.encodeToString(LEFT_SERIALIZER, left))
        } catch (_: IOException) {
            // Can't read them either: nothing to compare with later.
        }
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
                val kept = File(checkNotNull(record.pendingPutBack))
                // The player's own save since then is newer than the copy; the copy stays in the safety folder.
                if (savedSince(kept, access) || write(kept, access)) {
                    records.update { all ->
                        val now = all.games[key] ?: record
                        all.copy(games = all.games + (key to now.copy(pendingPutBack = null, lastError = null)))
                    }
                }
            }
    }

    private suspend fun savedSince(
        kept: File,
        access: SaveRootAccess,
    ): Boolean {
        val note = File(kept, LEFT).takeIf { it.isFile } ?: return false
        val left = JSON.decodeFromString(LEFT_SERIALIZER, note.readText())
        return left.any { (path, hash) -> (if (access.exists(path)) access.sha256(path) else null) != hash }
    }

    private companion object {
        const val LEFT = "left.json"
        val JSON = Json
        val LEFT_SERIALIZER = MapSerializer(String.serializer(), String.serializer().nullable)
    }
}
