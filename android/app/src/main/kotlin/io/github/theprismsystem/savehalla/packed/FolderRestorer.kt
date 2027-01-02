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
    private val access: (path: String) -> TimedFileAccess,
) : SaveRestorer {
    override fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult {
        val files = saves.of(request.collect.game)
        var isWhole = false
        return try {
            if (FolderUnit.isLocked(unit)) return RestoreResult.Refused(Refusal.SignedElsewhere)
            FolderUnit.read(unit, files) { incoming ->
                // This reads all of the unit, so a damaged one is known before anything is written.
                val hash = FolderUnit.contentHash(incoming)
                isWhole = true
                if (changedHere(request, files)) {
                    RestoreResult.Conflict
                } else {
                    replace(request, files, incoming)
                    RestoreResult.Restored(hash.encodeToByteArray())
                }
            }
        } catch (e: IOException) {
            // Of a whole unit, some files may be written already. The caller puts its safety copy back.
            RestoreResult.Refused(if (isWhole) Refusal.Io(e.message) else Refusal.Other(DAMAGED, e.message))
        }
    }

    private fun changedHere(
        request: RestoreRequest,
        files: PackedFiles,
    ): Boolean {
        if (request.overwriteLocal) return false
        val current = PackedFolder(request.collect, access).entriesLeft(files)
        return current.isNotEmpty() && FolderUnit.contentHash(current) != request.collect.state?.decodeToString()
    }

    private fun replace(
        request: RestoreRequest,
        files: PackedFiles,
        incoming: List<FolderUnit.Entry>,
    ) {
        val folder = PackedFolder(request.collect, access)
        val local = files.among(request.collect.listing)
        val spelling = Spelling(local)
        val written =
            incoming
                .map { entry ->
                    val path = spelling.of(checkNotNull(files.pathOf(entry.name)))
                    request.note(folder.real(path))
                    folder.write(path, entry)
                    path.lowercase()
                }.toSet()
        // Shared storage takes two spellings for one file, so one that was just written isn't removed by another name.
        val gone = local.filter { it.lowercase() !in written }
        gone.forEach(folder::remove)
        folder.removeEmpty(gone, within = saves.folders)
    }

    /** How [files], and each of the folders they are in, are spelled on the device. */
    private class Spelling(
        files: List<String>,
    ) {
        private val known =
            files
                .flatMap { file -> generateSequence(file) { it.substringBeforeLast('/', "").ifEmpty { null } } }
                .associateBy { it.lowercase() }

        /** [path] with the names that are there already, and its own where nothing is. */
        fun of(path: String): String =
            known[path.lowercase()]
                ?: if ('/' in path) "${of(path.substringBeforeLast('/'))}/${path.substringAfterLast('/')}" else path
    }

    private companion object {
        const val DAMAGED = "DAMAGED"
    }
}
