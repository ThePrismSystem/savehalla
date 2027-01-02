package io.github.theprismsystem.savehalla.core.files

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperFileWriter
import io.github.theprismsystem.savehalla.core.helper.PathFolders
import io.github.theprismsystem.savehalla.core.helper.PinnedFolders
import java.io.File
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

/** A folder's entries. [truncated] when the list stops short, past the entry limit or at something it couldn't open. */
data class Walked(
    val entries: List<FileEntry>,
    val truncated: Boolean = false,
)

/** Lists a folder the way the helper answers a walk, so both ways of reading a save root agree. */
object FolderWalk {
    const val MAX_ENTRIES = 20_000
    const val MAX_DEPTH = 12

    /**
     * Entries below [root], relative to it with `/` between names, at most [maxDepth] levels down
     * (capped at [MAX_DEPTH]). Stops after [MAX_ENTRIES] and skips what it can't open, and says so. It
     * doesn't say that a folder at the last level has more below it, as no known save is that deep.
     */
    fun walk(
        root: File,
        maxDepth: Int,
    ): Walked {
        val folders = PathFolders()
        val dir = attempt { folders.open(root) } ?: return Walked(emptyList(), truncated = true)
        return walk(folders, dir, maxDepth)
    }

    /**
     * Walks the opened folder [dir]. Each folder is opened in the one above it without following a
     * link. So one swapped for a link on the way can't lead the walk elsewhere.
     */
    fun walk(
        folders: PinnedFolders,
        dir: Int,
        maxDepth: Int,
    ): Walked {
        val found = Found(folders)
        found.list(dir, "", maxDepth.coerceIn(0, MAX_DEPTH))
        return Walked(found.entries, found.truncated)
    }

    private class Found(
        private val folders: PinnedFolders,
    ) {
        val entries = mutableListOf<FileEntry>()
        var truncated = false

        /** Adds what's in [dir], whose path below the walk's root is [prefix], down to [depth] more levels. */
        fun list(
            dir: Int,
            prefix: String,
            depth: Int,
        ) {
            if (depth == 0) return
            val names = attempt { names(folders.pathOf(dir, ".").toPath()) }
            if (names == null) truncated = true
            // A part is what a write cut off by a crash left behind, never one of the emulator's files.
            names.orEmpty().filterNot { it.endsWith(HelperFileWriter.PART_SUFFIX) }.forEach { name ->
                if (entries.size == MAX_ENTRIES) truncated = true else add(dir, name, prefix, depth)
            }
        }

        private fun add(
            dir: Int,
            name: String,
            prefix: String,
            depth: Int,
        ) {
            val attributes = attempt { folders.pathOf(dir, name).attributes() }
            if (attributes == null) {
                truncated = true
                return
            }
            val path = prefix + name
            entries += attributes.entry(path)
            if (attributes.isDirectory && depth > 1) {
                val child = attempt { folders.openChild(dir, name) }
                if (child == null) {
                    truncated = true
                } else {
                    list(child, "$path/", depth - 1)
                    folders.close(child)
                }
            }
        }

        private fun names(folder: Path): List<String> =
            Files.newDirectoryStream(folder).use { all -> all.map { it.fileName.toString() } }
    }

    private fun <T> attempt(read: () -> T): T? =
        try {
            read()
        } catch (_: IOException) {
            null
        } catch (_: DirectoryIteratorException) {
            null
        }
}

/** What's at this path itself. A link is described, never followed. */
internal fun File.attributes(): BasicFileAttributes =
    Files.readAttributes(toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)

internal fun BasicFileAttributes.entry(name: String) =
    FileEntry(name, isDirectory, if (isDirectory) 0 else size(), lastModifiedTime().toMillis())
