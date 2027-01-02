package io.github.theprismsystem.savehalla.core.files

import io.github.theprismsystem.savehalla.core.helper.HelperFileWriter
import io.github.theprismsystem.savehalla.core.helper.settle
import java.io.File
import java.io.InputStream
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** Replaces files whole, so that one is never seen or left half written. */
object WholeFile {
    private val PART_OPTIONS =
        setOf(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)

    /** Writes [content] to [target], with the time [mtimeMs] when set. [finish] makes the written part ready. */
    fun write(
        target: File,
        content: InputStream,
        mtimeMs: Long?,
        finish: (part: FileChannel, path: File, mtimeMs: Long?) -> Unit = ::settle,
    ) {
        target.parentFile.mkdirs()
        val part = File(target.path + HelperFileWriter.PART_SUFFIX)
        try {
            FileChannel.open(part.toPath(), PART_OPTIONS).use { channel ->
                content.copyTo(Channels.newOutputStream(channel))
                finish(channel, part, mtimeMs)
            }
            Files.move(
                part.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } finally {
            // Only there still when the write failed.
            part.delete()
        }
    }
}
