package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import java.io.IOException

/** A file that a failed restore wrote and that is back: what it [was] before, and the same content [now]. */
data class PutBackFile(
    val was: FileEntry,
    val now: FileEntry,
)

/**
 * What the files of a restore were before it wrote to them. A card that went back has another time, and other games
 * can have a save on it, so their downloads must know that it is the same card.
 */
internal class BeforeWrites(
    private val pass: PullPass,
) {
    private val entries = HashMap<String, FileEntry>()

    /** What a drive held of the game. Its safety copy is only that game's part, so that hash is another one. */
    private val onDrive = HashMap<String, String>()

    /** Notes the files at [paths], full paths, which were copied just now. */
    suspend fun note(paths: List<String>) =
        orNothing {
            entries += pass.access.entriesOf(paths)
            if (pass.isOnDrive) paths.forEach { onDrive[it] = pass.access.sha256(it) }
        }

    /** The files that went back from [kept], by path below the save root. One the player saved over is left out. */
    suspend fun putBack(kept: KeptCopy): Map<String, PutBackFile> {
        val files = HashMap<String, PutBackFile>()
        orNothing {
            val manifest = kept.manifest()
            val copied = manifest.origins.entries.associate { (name, origin) -> origin to manifest.seals[name]?.sha256 }
            pass.access.entriesOf(entries.keys).forEach { (path, now) ->
                val was = entries.getValue(path)
                // The time is read first, so a save made after that has another time than the one given here.
                if (SaveSnapshot.differs(was, now) && pass.access.sha256(path) == (onDrive[path] ?: copied[path])) {
                    files[path.removePrefix("${pass.run.saveRoot}/")] = PutBackFile(was, now)
                }
            }
        }
        return files
    }

    /** Without an answer, the next download of the card asks the player. */
    private suspend fun orNothing(read: suspend () -> Unit) =
        try {
            read()
        } catch (_: IOException) {
            // The restore itself meets the same fault, and tells it.
        }
}

/** The files at [paths] as their folders list them. */
private suspend fun SaveRootAccess.entriesOf(paths: Collection<String>): Map<String, FileEntry> =
    paths
        .groupBy { it.substringBeforeLast('/') }
        .flatMap { (folder, files) ->
            walk(folder, 1)
                ?.entries
                .orEmpty()
                .map { "$folder/${it.path}" to it }
                .filter { it.first in files }
        }.toMap()
