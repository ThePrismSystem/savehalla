package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.backup.PutBackNews
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File

/**
 * The files of another maker's game with the same ID that a stopped restore wrote to as well. Each is the save of that
 * game alone, so it goes back or stays by itself, whatever became of the save that the restore was for.
 */
internal class OtherMakersFiles(
    private val safety: SafetyCopies,
    private val records: JsonFileStore<SyncRecords>,
) {
    /**
     * Puts those of [kept], the copy of the game under [key], back as they were. One that changed since the restore
     * [left] it stays. Without a note of that, the file is kept among the older saves of its own game first.
     */
    suspend fun putBack(
        key: GameKey,
        kept: KeptCopy,
        left: Map<String, String?>?,
        access: SaveRootAccess,
    ) {
        val manifest = kept.manifest()
        val copies = manifest.origins.entries.associate { (name, origin) -> origin to name }
        for (path in kept.others) {
            val copy = copies[path]?.let { File(kept.folder, it) }
            val now = if (access.exists(path)) access.sha256(path) else null
            val isBack = now == copies[path]?.let { manifest.seals[it]?.sha256 }
            if (isBack || left != null && now != left[path]) continue
            if (left == null && now != null) keep(path, manifest.root, key, access)
            if (copy == null) access.remove(path) else access.write(path, copy)
        }
    }

    private suspend fun keep(
        path: String,
        root: String,
        key: GameKey,
        access: SaveRootAccess,
    ) {
        val name = "/${path.substringAfterLast('/')}"
        val owner =
            records
                .read()
                .games.entries
                .firstOrNull { (of, game) ->
                    of.pkg == key.pkg && of != key && game.snapshot.keys.any { it.endsWith(name) }
                }?.key
        safety.copyOf(listOf(path), (owner ?: key).path, root, access::copy)
        if (owner != null) {
            records.update { it.copy(putBackNews = it.putBackNews + (owner to PutBackNews(PutBackEnd.REPLACED))) }
        }
    }
}
