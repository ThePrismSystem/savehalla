package io.github.theprismsystem.savehalla.core.library

import org.apache.commons.compress.archivers.ArchiveException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.nio.channels.FileChannel
import java.util.zip.ZipException
import java.util.zip.ZipFile

/** An archive emulators open games from. */
internal interface GameArchive : Closeable {
    class Entry(
        val name: String,
        val size: Long,
    )

    /** The files in it, without its folders. */
    val files: Sequence<Entry>

    fun open(name: String): InputStream

    companion object {
        /** What a 7z may take to unpack: enough for the 64 MB dictionary of its highest usual setting. */
        const val MEMORY_KIB = 72 * 1024

        /**
         * The archive in [file], by its extension, or null when it's none. Some damage throws an IOException
         * instead.
         */
        fun open(
            file: File,
            memoryKiB: Int = MEMORY_KIB,
        ): GameArchive? =
            try {
                when (file.extension.lowercase()) {
                    "zip" -> Zip(ZipFile(file))
                    "7z" -> SevenZip(read7z(file, memoryKiB))
                    else -> null
                }
            } catch (_: ZipException) {
                null
            } catch (_: ArchiveException) {
                null
            } catch (_: EOFException) {
                null
            } catch (_: IllegalArgumentException) {
                // How Commons Compress reports some numbers in a 7z's header that can't be right.
                null
            }

        /** Commons Compress leaves the file open when the archive is damaged, so it's opened, and then closed, here. */
        private fun read7z(
            file: File,
            memoryKiB: Int,
        ): SevenZFile {
            val channel = FileChannel.open(file.toPath())
            var archive: SevenZFile? = null
            try {
                return SevenZFile
                    .builder()
                    .setSeekableByteChannel(channel)
                    .setDefaultName(file.name)
                    .setMaxMemoryLimitKiB(memoryKiB)
                    .get()
                    .also { archive = it }
            } finally {
                if (archive == null) channel.close()
            }
        }
    }

    private class Zip(
        private val zip: ZipFile,
    ) : GameArchive,
        Closeable by zip {
        override val files =
            zip
                .entries()
                .asSequence()
                .filter { !it.isDirectory }
                .map { Entry(it.name, it.size) }

        override fun open(name: String): InputStream = zip.getInputStream(zip.getEntry(name))
    }

    private class SevenZip(
        private val archive: SevenZFile,
    ) : GameArchive,
        Closeable by archive {
        private val stored = archive.entries.filter { !it.isDirectory && it.name != null }

        override val files = stored.asSequence().map { Entry(it.name, it.size) }

        override fun open(name: String): InputStream = archive.getInputStream(stored.first { it.name == name })
    }
}
