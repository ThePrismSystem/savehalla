package io.github.theprismsystem.savehalla.packed

import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.definitions.PackedFiles
import io.github.theprismsystem.savehalla.core.definitions.PackedSaves
import io.github.theprismsystem.savehalla.core.packed.FolderUnit
import io.github.theprismsystem.savehalla.core.sync.RestoreRequest
import io.github.theprismsystem.savehalla.core.sync.RestoreResult
import io.github.theprismsystem.savehalla.core.sync.SaveRestorer
import io.github.theprismsystem.savehalla.files.TimedFileAccess
import java.io.File
import java.io.IOException

/**
 * Writes a unit back that [FolderCollector] made. All of the game's files are replaced, each with its time. They keep
 * the names that are there already: the Xbox kernel matches names without case, and two spellings would be two folders.
 */
class FolderRestorer(
    private val saves: PackedSaves,
    private val access: TimedFileAccess,
) : SaveRestorer {
    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult {
        val collect = request.collect
        val files = saves.of(collect.game)
        val incoming =
            try {
                FolderUnit.read(unit, files)
            } catch (e: IOException) {
                return RestoreResult.Refused(Refusal.Other(DAMAGED, e.message))
            }
        return try {
            val current = PackedFolder(collect, access).entries(files)
            val changedHere =
                current.isNotEmpty() && FolderUnit.contentHash(current) != collect.state?.decodeToString()
            if (changedHere && !request.overwriteLocal) RestoreResult.Conflict else replace(request, files, incoming)
        } catch (e: IOException) {
            // Some files may be written already. The caller puts its safety copy back.
            RestoreResult.Refused(Refusal.Io(e.message))
        }
    }

    private fun replace(
        request: RestoreRequest,
        files: PackedFiles,
        incoming: List<FolderUnit.Entry>,
    ): RestoreResult {
        val folder = PackedFolder(request.collect, access)
        val local = files.among(request.collect.listing)
        val whole = local.associateBy { it.lowercase() }
        val folders = local.map(files::folderOf).associateBy { it.lowercase() }

        fun spelled(path: String): String {
            val named = files.folderOf(path)
            return whole[path.lowercase()] ?: ((folders[named.lowercase()] ?: named) + path.removePrefix(named))
        }
        val written =
            incoming
                .map { entry ->
                    val path = spelled(checkNotNull(files.pathOf(entry.name)))
                    request.note(folder.real(path))
                    folder.write(path, entry)
                    path.lowercase()
                }.toSet()
        // Shared storage takes two spellings for one file, so one that was just written isn't removed by another name.
        val gone = local.filter { it.lowercase() !in written }
        gone.forEach(folder::remove)
        folder.removeEmpty(gone, within = saves.folders)
        return RestoreResult.Restored(FolderUnit.contentHash(incoming).encodeToByteArray())
    }

    private companion object {
        const val DAMAGED = "DAMAGED"
    }
}
