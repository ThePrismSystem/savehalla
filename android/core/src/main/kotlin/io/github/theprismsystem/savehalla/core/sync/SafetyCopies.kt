package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.FileHasher
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.security.MessageDigest

/** One game's files as they were at [atMs], in [folder]. [paths] are relative to [root], the save root then. */
data class SafetyCopy(
    val folder: File,
    val atMs: Long,
    val root: String,
    val paths: List<String>,
)

/**
 * Copies of the files a pull is about to replace. Each pull has one folder, named by when it was
 * made. Copies are kept [keepMs], so a save that was replaced can still be put back.
 */
class SafetyCopies(
    private val dir: File,
    private val now: () -> Long,
    private val keepMs: Long = KEEP_MS,
) {
    /**
     * Copies [paths], relative to [root], with [copy] (which gets each file's full path) into a
     * new folder for [game]. Null when there is nothing to copy.
     */
    suspend fun keep(
        game: String,
        root: String,
        paths: List<String>,
        copy: suspend (String, File) -> Unit,
    ): File? = if (paths.isEmpty()) null else open(game, root, paths, copy).folder

    /** As [keep], but with a folder even for no files, for the note of what a restore writes. */
    internal suspend fun open(
        game: String,
        root: String,
        paths: List<String>,
        copy: suspend (String, File) -> Unit,
    ): KeptCopy {
        val folder = newFolder(game)
        val kept = KeptCopy(folder)
        var whole = false
        try {
            paths.forEach { path -> copy("$root/$path", File(folder, path).also { it.parentFile.mkdirs() }) }
            kept.describe(KeptCopy.Manifest(game, root, paths))
            whole = true
        } finally {
            if (!whole) kept.discard()
        }
        return kept
    }

    /** A new copy of the files [kept] holds, as they are now. Those that are gone are left out. */
    internal suspend fun again(
        kept: KeptCopy,
        exists: suspend (String) -> Boolean,
        copy: suspend (String, File) -> Unit,
    ): File? {
        val manifest = kept.manifest()
        val there = manifest.paths.filter { exists("${manifest.root}/$it") }
        return keep(manifest.game, manifest.root, there, copy)
    }

    /** The copies kept of [game]'s files, newest first. */
    fun of(game: String): List<SafetyCopy> =
        folders()
            .mapNotNull { (folder, atMs) ->
                KeptCopy(folder)
                    .whole()
                    ?.takeIf { it.game == game && it.paths.isNotEmpty() }
                    ?.let { SafetyCopy(folder, atMs, it.root, it.paths) }
            }.sortedByDescending { it.atMs }

    /**
     * Deletes the copies [keepMs] old or older, except those in [pending], which a stopped restore
     * still needs. A copy named with a time no clock should have shown gets the present one. Its
     * age can't be told, so it's kept [keepMs] from now.
     */
    fun prune(pending: Set<String> = emptySet()) {
        val now = now()
        // Before the clock is set nothing's age can be told.
        if (now < EARLIEST) return
        folders().filter { (folder, _) -> folder.path !in pending }.forEach { (folder, atMs) ->
            if (atMs !in EARLIEST..now) {
                folder.renameTo(freeName("$now-${folder.name.substringAfter('-')}"))
            } else if (atMs <= now - keepMs) {
                folder.deleteRecursively()
            }
        }
    }

    private fun freeName(base: String): File =
        generateSequence(1) { it + 1 }
            .map { File(dir, if (it == 1) base else "$base-$it") }
            .first { !it.exists() }

    /** The folders of copies, each with the time in its name. */
    private fun folders(): List<Pair<File, Long>> =
        dir.listFiles().orEmpty().mapNotNull { folder ->
            folder.name
                .substringBefore('-')
                .toLongOrNull()
                ?.let { folder to it }
        }

    /** A new folder for [game]'s copy. Throws when it can't be made, as on a full or read-only card. */
    private fun newFolder(game: String): File {
        val base = "${now()}-${sha256(game).take(NAME_HASH)}"
        Files.createDirectories(dir.toPath())
        for (n in 1..MAX_TRIES) {
            val folder = File(dir, if (n == 1) base else "$base-$n")
            try {
                return Files.createDirectory(folder.toPath()).toFile()
            } catch (_: FileAlreadyExistsException) {
                // Another copy of the same game in the same moment. Try the next name.
            }
        }
        throw IOException("Couldn't make a folder for the safety copy in $dir")
    }

    private fun sha256(text: String): String =
        FileHasher.hex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

    companion object {
        const val KEEP_MS = 30L * 24 * 60 * 60 * 1_000

        /** The start of 2025, before SaveHalla existed: a clock that shows an earlier time isn't set yet. */
        const val EARLIEST = 1_735_689_600_000L
        private const val NAME_HASH = 12

        /** Names tried for one game's copies made in the same millisecond. */
        private const val MAX_TRIES = 100
    }
}
