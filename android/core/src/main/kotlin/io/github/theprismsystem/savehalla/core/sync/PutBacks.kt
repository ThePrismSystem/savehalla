package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * Writes safety copies back after a restore that stopped partway. This happens at once, or on the
 * emulator's next run, unless the player has saved over what the restore left by then.
 */
class PutBacks(
    private val safety: SafetyCopies,
    private val records: JsonFileStore<SyncRecords>,
) {
    /** Writes [kept] back where it came from and removes what the restore added. False when that failed too. */
    internal suspend fun write(
        kept: KeptCopy,
        access: SaveRootAccess,
    ): Boolean =
        try {
            kept.putBack { path, from -> access.write(path, from) }
            kept.added().filter { access.exists(it) }.forEach { access.remove(it) }
            true
        } catch (_: IOException) {
            false
        }

    /**
     * Notes in [kept] what the stopped restore left in each file, so the later put-back can tell
     * whether the player has saved since. Without the note, the put-back goes ahead.
     */
    internal suspend fun noteLeft(
        kept: KeptCopy,
        access: SaveRootAccess,
    ) {
        val note = File(kept.folder, LEFT)
        try {
            val touched = kept.origins() + kept.added()
            val left = touched.associateWith { if (access.exists(it)) access.sha256(it) else null }
            val whole = File(kept.folder, "$LEFT.tmp")
            whole.writeText(JSON.encodeToString(LEFT_SERIALIZER, left))
            if (!whole.renameTo(note)) throw IOException("Couldn't write $note")
        } catch (_: IOException) {
            // Can't read them either: nothing to compare with later.
        }
    }

    /**
     * Writes back [pkg]'s safety copies that didn't go back when their restore stopped. Returns the
     * paths of the games whose copy is gone or damaged. Those are waited for no longer.
     */
    suspend fun pending(
        pkg: String,
        access: SaveRootAccess,
    ): List<String> {
        val lost = mutableListOf<String>()
        records.read().pendingPutBacks.filterKeys { it.pkg == pkg }.forEach { (key, path) ->
            val kept = KeptCopy(File(path))
            if (kept.whole() == null) {
                lost += key.path
                records.update { it.withoutPutBack(key, COPY_LOST) }
            } else if (savedSince(kept, access) || (asLeft(kept, access) && write(kept, access))) {
                // The player's own save since then is newer than the copy, which stays in the safety folder.
                records.update { it.withoutPutBack(key) }
            }
        }
        return lost
    }

    /**
     * Keeps a copy of the files as they are when nothing says what the restore left in them, as
     * after the app was killed. The player may have saved over them since. False when that can't be
     * done yet.
     */
    private suspend fun asLeft(
        kept: KeptCopy,
        access: SaveRootAccess,
    ): Boolean {
        if (left(kept) != null) return true
        return try {
            safety.again(kept, access::exists, access::copy)
            noteLeft(kept, access)
            true
        } catch (_: IOException) {
            false
        }
    }

    private suspend fun savedSince(
        kept: KeptCopy,
        access: SaveRootAccess,
    ): Boolean =
        left(kept).orEmpty().any { (path, hash) -> (if (access.exists(path)) access.sha256(path) else null) != hash }

    /** What [noteLeft] noted, or null without a note that reads. */
    private fun left(kept: KeptCopy): Map<String, String?>? =
        File(kept.folder, LEFT).takeIf { it.isFile }?.let { note ->
            try {
                JSON.decodeFromString(LEFT_SERIALIZER, note.readText())
            } catch (_: SerializationException) {
                null
            }
        }

    private companion object {
        const val LEFT = "left.json"
        const val COPY_LOST = "A restore stopped partway, and the copy of the save from before it is gone"
        val JSON = Json
        val LEFT_SERIALIZER = MapSerializer(String.serializer(), String.serializer().nullable)
    }
}

/**
 * These records with nothing left to put back for the game under [key]. With [error], which is noted on
 * it, the files stay as the stopped restore left them, so sigil's word that it didn't finish counts.
 */
private fun SyncRecords.withoutPutBack(
    key: GameKey,
    error: String? = null,
): SyncRecords =
    copy(
        pendingPutBacks = pendingPutBacks - key,
        unfinished = unfinished - key,
        sigilState = sigilState + listOfNotNull(unfinished[key]?.takeIf { error != null }?.let { it.key to it.state }),
        games = games[key]?.let { games + (key to it.copy(errors = it.errors.copy(pull = error))) } ?: games,
    )
