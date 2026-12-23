package io.github.theprismsystem.savehalla.core.files

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.EnumSet

/** Lists a folder the way the helper answers a walk, so both ways of reading a save root agree. */
object FolderWalk {
    const val MAX_ENTRIES = 20_000
    const val MAX_DEPTH = 12

    /**
     * Entries below [root], relative to it with `/` between names, at most [maxDepth] levels down
     * (capped at [MAX_DEPTH]). Stops after [MAX_ENTRIES]; skips what it can't open.
     */
    fun walk(
        root: File,
        maxDepth: Int,
    ): List<FileEntry> {
        val start = root.toPath()
        val entries = mutableListOf<FileEntry>()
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
                ): FileVisitResult = FileVisitResult.CONTINUE

                private fun add(
                    path: Path,
                    attrs: BasicFileAttributes,
                ): FileVisitResult {
                    if (path == start) return FileVisitResult.CONTINUE
                    val relative = start.relativize(path).joinToString("/")
                    entries += FileEntry(relative, attrs.isDirectory, attrs.size(), attrs.lastModifiedTime().toMillis())
                    return if (entries.size >= MAX_ENTRIES) FileVisitResult.TERMINATE else FileVisitResult.CONTINUE
                }
            }
        Files.walkFileTree(start, EnumSet.noneOf(FileVisitOption::class.java), maxDepth.coerceIn(0, MAX_DEPTH), visitor)
        return entries
    }
}
