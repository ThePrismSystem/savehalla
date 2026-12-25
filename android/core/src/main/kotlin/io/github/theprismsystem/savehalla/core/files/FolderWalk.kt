package io.github.theprismsystem.savehalla.core.files

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperFileWriter
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.EnumSet

/** A folder's entries; [truncated] when the list stops short, past the entry limit or at something it couldn't open. */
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
     * (capped at [MAX_DEPTH]). Stops after [MAX_ENTRIES] and skips what it can't open, and says so.
     */
    fun walk(
        root: File,
        maxDepth: Int,
    ): Walked {
        val start = root.toPath()
        val entries = mutableListOf<FileEntry>()
        var truncated = false
        val visitor =
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(
                    dir: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult = add(dir, attrs)

                override fun visitFile(
                    file: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult = add(file, attrs)

                override fun visitFileFailed(
                    file: Path,
                    exc: IOException,
                ): FileVisitResult {
                    truncated = true
                    return FileVisitResult.CONTINUE
                }

                private fun add(
                    path: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult {
                    // A part is what a write cut off by a crash left behind, never one of the emulator's files.
                    val part = path.fileName.toString().endsWith(HelperFileWriter.PART_SUFFIX)
                    if (path == start || part) return FileVisitResult.CONTINUE
                    val full = entries.size == MAX_ENTRIES
                    if (full) {
                        truncated = true
                    } else {
                        val relative = start.relativize(path).joinToString("/")
                        entries +=
                            FileEntry(relative, attrs.isDirectory, attrs.size(), attrs.lastModifiedTime().toMillis())
                    }
                    return if (full) FileVisitResult.TERMINATE else FileVisitResult.CONTINUE
                }
            }
        Files.walkFileTree(start, EnumSet.noneOf(FileVisitOption::class.java), maxDepth.coerceIn(0, MAX_DEPTH), visitor)
        return Walked(entries, truncated)
    }
}
