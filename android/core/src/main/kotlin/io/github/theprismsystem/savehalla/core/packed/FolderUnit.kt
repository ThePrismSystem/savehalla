package io.github.theprismsystem.savehalla.core.packed

import io.github.theprismsystem.savehalla.core.definitions.PackedFiles
import io.github.theprismsystem.savehalla.core.library.FileHasher
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.attribute.FileTime
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * A save unit that SaveHalla makes for a layout sigil doesn't know: a zip of the game's files, each with its time.
 * It is hashed as RomM hashes a zip (assets_handler `hash_zip_contents`). For hakuX, which keeps the Xbox's E: drive
 * as folders, it is the same unit as sigil's (argosy-sigil's docs/platforms/xbox.md), which sigil makes only from a
 * disk image.
 */
object FolderUnit {
    /** One file of a unit. [open] gives what is in it, which can be too large to hold in memory. */
    class Entry(
        val name: String,
        val mtimeMs: Long,
        val open: () -> InputStream,
    ) {
        constructor(name: String, bytes: ByteArray, mtimeMs: Long) : this(name, mtimeMs, bytes::inputStream)
    }

    fun contentHash(entries: List<Entry>): String = combined(entries.associate { it.name to FileHasher.md5(it.open()) })

    /** Packs [entries] in [into], and gives the content hash of exactly what went in. */
    fun write(
        entries: List<Entry>,
        into: File,
    ): String =
        ZipOutputStream(into.outputStream().buffered()).use { zip ->
            val hashes =
                entries.sortedBy { it.name }.associate { entry ->
                    zip.putNextEntry(
                        ZipEntry(entry.name).apply {
                            time = entry.mtimeMs
                            lastModifiedTime = FileTime.fromMillis(entry.mtimeMs)
                        },
                    )
                    (entry.name to FileHasher.md5(entry.open(), zip)).also { zip.closeEntry() }
                }
            combined(hashes)
        }

    /** What [block] makes of the unit's files. The unit is refused whole when any isn't one of [files]. */
    fun <T> read(
        unit: File,
        files: PackedFiles,
        block: (List<Entry>) -> T,
    ): T =
        ZipFile(unit).use { zip ->
            val entries =
                zip
                    .entries()
                    .toList()
                    .filter { !it.isDirectory }
                    .map { entry ->
                        if (files.pathOf(entry.name) == null) {
                            throw IOException("The save from RomM holds ${entry.name}, which isn't this game's")
                        }
                        Entry(entry.name, entry.lastModifiedTime.toMillis()) { zip.getInputStream(entry) }
                    }.sortedBy { it.name }
                    .ifEmpty { throw IOException("The save from RomM has no files in it") }
            block(entries)
        }

    /**
     * Whether sigil made the Xbox saves in [unit] with signatures that no console has, for a restore to replace. A
     * game takes such a save for a damaged one.
     */
    fun isLocked(unit: File): Boolean = ZipFile(unit).use { it.comment == LOCKED }

    /** Sigil's comment on such a unit (docs/platforms/xbox.md). */
    private const val LOCKED = "sigil xbox-locked-zero"

    /** One hash for the MD5 of each file, by name. */
    private fun combined(hashes: Map<String, String>): String =
        FileHasher.md5(
            hashes
                .toSortedMap()
                .map { (name, md5) -> "$name:$md5" }
                .joinToString("\n")
                .byteInputStream(),
        )
}
