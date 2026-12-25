package io.github.theprismsystem.savehalla.xbox

import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.core.xbox.XboxSaveUnit
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import io.github.theprismsystem.savehalla.files.join
import java.io.File
import java.io.IOException

/**
 * Writes an Xbox unit back to a drive kept as folders: the game's two folders are replaced, each
 * file with its time, under the folder names the drive already uses, since the kernel matches names
 * without case and two spellings would be two folders.
 */
class XboxFolderRestorer(
    private val access: TimedFileAccess,
) : SaveRestorer {
    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult {
        val collect = request.collect
        val saveId = collect.game.saveId
        val incoming =
            try {
                XboxSaveUnit.read(unit, saveId)
            } catch (e: IOException) {
                return RestoreResult.Refused(Refusal.Other(DAMAGED, e.message))
            }
        return try {
            val current = XboxDrive.entries(access, collect.saveRoot, collect.listing, saveId)
            val changedHere =
                current.isNotEmpty() && XboxSaveUnit.contentHash(current) != collect.state?.decodeToString()
            if (changedHere && !request.overwriteLocal) RestoreResult.Conflict else replace(request, incoming)
        } catch (e: IOException) {
            // Some files may be written already; the caller puts its safety copy back.
            RestoreResult.Refused(Refusal.Io(e.message))
        }
    }

    private fun replace(
        request: RestoreRequest,
        incoming: List<XboxSaveUnit.Entry>,
    ): RestoreResult {
        val collect = request.collect
        val local = XboxSaveUnit.members(collect.listing, collect.game.saveId)
        val folders = local.associate { folderKey(it) to it.split('/').take(2).joinToString("/") }
        val written =
            incoming
                .map { entry ->
                    val parts = entry.name.split('/', limit = 3)
                    val path = "${folders[folderKey(entry.name)] ?: "${parts[0]}/${parts[1]}"}/${parts[2]}"
                    request.note(join(collect.saveRoot, path))
                    access.write(collect.saveRoot, path, entry.bytes, entry.mtimeMs)
                    path
                }.toSet()
        local.filter { it !in written }.forEach { access.remove(collect.saveRoot, it) }
        val hash = XboxSaveUnit.contentHash(incoming)
        return RestoreResult.Restored(hash, hash.encodeToByteArray())
    }

    /** A member's area and id, compared without case. */
    private fun folderKey(path: String) =
        path
            .split('/')
            .take(2)
            .joinToString("/")
            .lowercase()

    private companion object {
        const val DAMAGED = "DAMAGED"
    }
}
