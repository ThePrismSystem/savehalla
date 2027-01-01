package io.github.theprismsystem.savehalla.core.packed

import io.github.theprismsystem.savehalla.core.definitions.PackedFiles
import java.io.File
import java.io.IOException
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * A save unit that SaveHalla makes for a layout sigil doesn't know: a zip of the game's files, each with its time.
 * It is hashed as RomM hashes a zip (assets_handler `hash_zip_contents`). For an Xbox drive kept as folders, as hakuX
 * keeps its E: drive, it is the same unit as sigil's (docs/platforms/xbox.md), which sigil makes only from a disk image.
 */
object FolderUnit {
    class Entry(
        val name: String,
        val bytes: ByteArray,
        val mtimeMs: Long,
    )

    fun contentHash(entries: List<Entry>): String = combined(entries)

    fun write(
        entries: List<Entry>,
        into: File,
    ) {
        ZipOutputStream(into.outputStream().buffered()).use { zip ->
            entries.sortedBy { it.name }.forEach { entry ->
                zip.putNextEntry(
                    ZipEntry(entry.name).apply {
                        time = entry.mtimeMs
                        lastModifiedTime = FileTime.fromMillis(entry.mtimeMs)
                    },
                )
                zip.write(entry.bytes)
                zip.closeEntry()
            }
        }
    }

    /** The unit's files, refused whole when any isn't one of [files]. */
    fun read(
        unit: File,
        files: PackedFiles,
    ): List<Entry> =
        ZipFile(unit).use { zip ->
            zip
                .entries()
                .toList()
                .filter { !it.isDirectory }
                .map { entry ->
                    val name = entry.name
                    if (files.nameOf(name) == null) {
                        throw IOException("The save from RomM holds $name, which isn't this game's")
                    }
                    Entry(
                        name,
                        zip.getInputStream(entry).use { it.readBytes() },
                        entry.lastModifiedTime.toMillis(),
                    )
                }.sortedBy { it.name }
                .ifEmpty { throw IOException("The save from RomM has no files in it") }
        }

    private fun combined(entries: List<Entry>): String =
        md5(entries.sortedBy { it.name }.joinToString("\n") { "${it.name}:${md5(it.bytes)}" }.encodeToByteArray())

    private fun md5(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
}
