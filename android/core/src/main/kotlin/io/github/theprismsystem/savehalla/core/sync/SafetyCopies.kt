package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.FileHasher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.security.MessageDigest

/**
 * Copies of the files a pull is about to replace, one folder per pull named by when it was made,
 * kept [keepMs] so a save that was replaced can still be put back.
 */
class SafetyCopies(
    private val dir: File,
    private val now: () -> Long,
    private val keepMs: Long = KEEP_MS,
) {
    @Serializable
    private data class Manifest(
        val game: String,
        val root: String,
        val paths: List<String>,
    )

    /**
     * Copies [paths], relative to [root], with [copy] (which gets each file's full path) into a
     * new folder for [game]. Null when there is nothing to copy.
     */
    suspend fun keep(
        game: String,
        root: String,
        paths: List<String>,
        copy: suspend (String, File) -> Unit,
    ): File? {
        if (paths.isEmpty()) return null
        val folder = newFolder(game)
        paths.forEach { path -> copy("$root/$path", File(folder, path).also { it.parentFile.mkdirs() }) }
        File(folder, MANIFEST).writeText(JSON.encodeToString(Manifest.serializer(), Manifest(game, root, paths)))
        return folder
    }

    /** Where each file of [kept] was copied from. */
    fun origins(kept: File): List<String> {
        val manifest = JSON.decodeFromString(Manifest.serializer(), File(kept, MANIFEST).readText())
        return manifest.paths.map { "${manifest.root}/$it" }
    }

    /** Writes each file of [kept] back where it was copied from, with [write]. */
    suspend fun putBack(
        kept: File,
        write: suspend (String, File) -> Unit,
    ) {
        val manifest = JSON.decodeFromString(Manifest.serializer(), File(kept, MANIFEST).readText())
        manifest.paths.forEach { path -> write("${manifest.root}/$path", File(kept, path)) }
    }

    /** Deletes the copies [keepMs] old or older. */
    fun prune() {
        val cutoff = now() - keepMs
        dir
            .listFiles()
            .orEmpty()
            .filter { folder ->
                folder.name
                    .substringBefore('-')
                    .toLongOrNull()
                    ?.let { it <= cutoff } == true
            }.forEach { it.deleteRecursively() }
    }

    /** A new folder for [game]'s copy; throws when it can't be made, as on a full or read-only card. */
    private fun newFolder(game: String): File {
        val base = "${now()}-${sha256(game).take(NAME_HASH)}"
        Files.createDirectories(dir.toPath())
        for (n in 1..MAX_TRIES) {
            val folder = File(dir, if (n == 1) base else "$base-$n")
            try {
                return Files.createDirectory(folder.toPath()).toFile()
            } catch (_: FileAlreadyExistsException) {
                // Another copy of the same game in the same moment; try the next name.
            }
        }
        throw IOException("Couldn't make a folder for the safety copy in $dir")
    }

    private fun sha256(text: String): String =
        FileHasher.hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

    companion object {
        const val KEEP_MS = 30L * 24 * 60 * 60 * 1_000
        private const val NAME_HASH = 12

        /** Names tried for one game's copies made in the same millisecond. */
        private const val MAX_TRIES = 100
        private const val MANIFEST = "manifest.json"
        private val JSON = Json
    }
}
