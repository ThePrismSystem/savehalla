package io.github.theprismsystem.savehalla.xbox

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.xbox.XboxSaveUnit
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import java.io.File

/** Collects a game's saves from an Xbox drive kept as folders, as hakuX keeps its E: drive. */
class XboxFolderCollector(
    private val access: TimedFileAccess,
) : SaveCollector {
    override fun collect(
        request: CollectRequest,
        into: File,
    ): CollectResult {
        val entries = XboxDrive.entries(access, request.saveRoot, request.listing, request.game.saveId)
        if (entries.isEmpty()) return CollectResult.NoSaves
        XboxSaveUnit.write(entries, into)
        val hash = XboxSaveUnit.contentHash(entries)
        return CollectResult.Collected(
            "${request.game.saveId.lowercase()}.zip",
            hash,
            XboxSaveUnit.identityHash(entries),
            if (request.state?.decodeToString() == hash) SaveChange.UNCHANGED else SaveChange.CHANGED,
            state = hash.encodeToByteArray(),
            size = into.length(),
        )
    }

    override fun cardIds(
        layout: String,
        saveRoot: String,
        cardPath: String,
    ): List<String> = emptyList()

    override fun subdirs(layout: String): List<String> = XboxSaveUnit.AREAS

    override fun profiles(
        layout: String,
        saveRoot: String,
    ): List<String> = emptyList()
}

/** The game's files on the drive, read with their times. */
internal object XboxDrive {
    fun entries(
        access: TimedFileAccess,
        root: String,
        listing: List<String>,
        saveId: String,
    ): List<XboxSaveUnit.Entry> =
        XboxSaveUnit.members(listing, saveId).mapNotNull { path ->
            val bytes = access.read(root, path) ?: return@mapNotNull null
            XboxSaveUnit.Entry(XboxSaveUnit.entryName(path), bytes, access.mtime(root, path) ?: 0)
        }
}
