package io.github.theprismsystem.savehalla.core.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * One [folder] of [SafetyCopies]: the copied files and what they are. It also holds a note of each
 * file that the restore then writes. So putting the copies back also removes the files the restore
 * added.
 */
internal class KeptCopy(
    val folder: File,
) {
    /** The [paths], relative to [root], copied for [game]. */
    @Serializable
    data class Manifest(
        val game: String,
        val root: String,
        val paths: List<String>,
    )

    fun describe(manifest: Manifest) =
        File(folder, MANIFEST).writeText(JSON.encodeToString(Manifest.serializer(), manifest))

    fun manifest(): Manifest =
        try {
            JSON.decodeFromString(Manifest.serializer(), File(folder, MANIFEST).readText())
        } catch (e: SerializationException) {
            throw IOException("The safety copy in $folder is damaged", e)
        }

    /** The manifest of a copy that can be put back: it says what it holds, and holds it. */
    fun whole(): Manifest? =
        try {
            manifest().takeIf { it.paths.all { path -> File(folder, path).isFile } }
        } catch (_: IOException) {
            null
        }

    /** Where each file was copied from. */
    fun origins(): List<String> = manifest().let { m -> m.paths.map { "${m.root}/$it" } }

    /** Notes, before it happens, that a restore writes the file at [path]. [added] when there was none. */
    fun noteWrite(
        path: String,
        added: Boolean,
    ) {
        val mark = if (added) ADDED else REPLACED
        File(folder, WRITES).appendText(mark + JSON.encodeToString(String.serializer(), path) + "\n")
    }

    /** Whether a restore got as far as writing a file. */
    val wrote: Boolean get() = File(folder, WRITES).isFile

    /** The full paths of the files a restore wrote where there were none. */
    fun added(): List<String> {
        val lines = File(folder, WRITES).takeIf { it.isFile }?.readLines().orEmpty()
        return lines
            .filter { it.startsWith(ADDED) }
            .mapNotNull { line ->
                try {
                    JSON.decodeFromString(String.serializer(), line.removePrefix(ADDED))
                } catch (_: SerializationException) {
                    // Cut off as the device went down, so before the write it was for.
                    null
                }
            }.distinct()
    }

    /** Writes each file back where it was copied from, with [write]. */
    suspend fun putBack(write: suspend (String, File) -> Unit) {
        val manifest = manifest()
        manifest.paths.forEach { path -> write("${manifest.root}/$path", File(folder, path)) }
    }

    fun discard() {
        folder.deleteRecursively()
    }

    private companion object {
        const val MANIFEST = "manifest.json"
        const val WRITES = "writes.txt"
        const val ADDED = "+"
        const val REPLACED = "="
        val JSON = Json
    }
}
