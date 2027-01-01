package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.XboxDriveImage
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
    private val drives: DriveSaves? = null,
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
            if (isOnMissingCard(kept, kept.whole(), access)) return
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
     * What became of the waiting safety copies, by game path. Those of [lost] are gone or damaged and
     * waited for no longer. Those of [replaced] went back over files the player may have saved since,
     * which are now a safety copy themselves. Those of [mixed] hold saves of other games too, so they
     * didn't go back. Those of [onDrive] are empty, as the game had no save before, and what the restore wrote to
     * the Xbox drive can't be removed.
     */
    data class Done(
        val lost: List<String> = emptyList(),
        val replaced: List<String> = emptyList(),
        val mixed: List<String> = emptyList(),
        val onDrive: List<String> = emptyList(),
    )

    /** Writes back [pkg]'s safety copies that didn't go back when their restore stopped. */
    suspend fun pending(
        pkg: String,
        access: SaveRootAccess,
    ): Done {
        val lost = mutableListOf<String>()
        val replaced = mutableListOf<String>()
        val mixed = mutableListOf<String>()
        val onDrive = mutableListOf<String>()
        records.read().pendingPutBacks.filterKeys { it.pkg == pkg }.forEach { (key, path) ->
            val kept = KeptCopy(File(path))
            val manifest = kept.whole(read = true)
            // Without the card, its files look removed. They wait until it is in.
            if (isOnMissingCard(kept, manifest, access)) return@forEach
            val files = reach(kept, manifest, access)
            if (manifest == null) {
                lost += key.path
                records.update { it.withoutPutBack(key, COPY_LOST) }
            } else if (SwitchFolders.holdOthers(
                    manifest.paths + kept.added().map { it.removePrefix("${manifest.root}/") },
                )
            ) {
                // An earlier version took a folder of many games for one save. The others may be played since.
                mixed += key.path
                records.update { it.withoutPutBack(key, COPY_MIXED) }
            } else if (files == null) {
                val isClean = isSoundOnDrive(key, kept, checkNotNull(manifest).root, access)
                if (!isClean) onDrive += key.path
                records.update { it.withoutPutBack(key, if (isClean) null else LEFT_ON_DRIVE) }
            } else if (savedSince(kept, files)) {
                // The player's own save since then is newer than the copy, which stays in the safety folder.
                records.update { it.withoutPutBack(key) }
            } else if (asLeft(kept, files) && write(kept, files)) {
                if (File(kept.folder, UNSURE).isFile) replaced += key.path
                records.update { it.withoutPutBack(key) }
            }
        }
        return Done(lost, replaced, mixed, onDrive)
    }

    private suspend fun isOnMissingCard(
        kept: KeptCopy,
        manifest: KeptCopy.Manifest?,
        access: SaveRootAccess,
    ): Boolean =
        manifest != null &&
            access.offMissingCard((manifest.origins.values + kept.added()).map(access::realPath)) != null

    /**
     * What to write [kept] back with. For one of a drive, that is the one game's saves there. Null when there is
     * nothing to write back, as the game had no save and sigil can't take one off a drive.
     */
    private fun reach(
        kept: KeptCopy,
        manifest: KeptCopy.Manifest?,
        access: SaveRootAccess,
    ): SaveRootAccess? =
        if (manifest != null && XboxDriveImage.FILE in manifest.paths) {
            XboxDriveImage.gameIn(File(kept.folder, XboxDriveImage.FILE))?.let { game ->
                checkNotNull(drives).over(access, manifest.root, game)
            }
        } else {
            access
        }

    /**
     * Whether nothing half written is on the drive after the stopped restore that [kept] is of, for a game that had no
     * save there before: nothing was written, or the player has saved since. Sigil's note of the restore has its ID.
     */
    private suspend fun isSoundOnDrive(
        key: GameKey,
        kept: KeptCopy,
        root: String,
        access: SaveRootAccess,
    ): Boolean {
        val left = left(kept)
        val id =
            records
                .read()
                .unfinished[key]
                ?.key
                ?.saveId
        return when {
            !kept.wrote || left?.values?.all { it.isNullOrEmpty() } == true -> true
            left == null || id == null -> false
            else ->
                try {
                    savedSince(kept, checkNotNull(drives).over(access, root, XboxDriveImage.gameOf(id)))
                } catch (_: IOException) {
                    false
                }
        }
    }

    /**
     * Keeps a copy of the files as they are when nothing says what the restore left in them, as
     * after the app was killed. The player may have saved over them since, also over those the
     * restore added. False when that can't be done yet.
     */
    private suspend fun asLeft(
        kept: KeptCopy,
        access: SaveRootAccess,
    ): Boolean {
        if (left(kept) != null) return true
        return try {
            if (safety.again(kept, access::exists, access::copy) != null) File(kept.folder, UNSURE).writeText("")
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

        /** Marks a copy whose restore's files were kept too, as they could be the player's. */
        const val UNSURE = "unsure"
        const val COPY_MIXED =
            "A restore stopped partway, and the backup from before it also holds saves of other games"
        const val COPY_LOST = "A restore stopped partway, and the backup of the save from before it is gone"
        const val LEFT_ON_DRIVE =
            "A restore stopped partway, and SaveHalla can't remove what it wrote to the Xbox drive. " +
                "Restore the save again."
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
