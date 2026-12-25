package io.github.theprismsystem.savehalla.core.xbox

import java.io.File
import java.io.IOException
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Sigil's Xbox unit (docs/platforms/xbox.md) built from a drive kept as folders, as hakuX keeps its
 * E: drive; sigil 2.0.0 reads Xbox saves only from a disk image. The unit is a zip of the game's
 * `UDATA/<save id>/` and `TDATA/<save id>/` files, each with its time on the drive, hashed as RomM
 * hashes a zip (assets_handler `hash_zip_contents` and `zip_identity_hash`).
 */
object XboxSaveUnit {
    /** SaveHalla's own layout name for such a drive; it is also the emulator's tag in RomM. */
    const val LAYOUT = "hakux"
    val AREAS = listOf("UDATA", "TDATA")
    private const val PARTS = 3

    class Entry(
        val name: String,
        val bytes: ByteArray,
        val mtimeMs: Long,
    )

    /** The listed files, relative to the drive, that are [saveId]'s; names are matched without case. */
    fun members(
        listing: List<String>,
        saveId: String,
    ): List<String> =
        listing
            .filter { path ->
                val parts = path.split('/', limit = PARTS)
                parts.size == PARTS &&
                    AREAS.any { it.equals(parts[0], ignoreCase = true) } &&
                    parts[1].equals(saveId, ignoreCase = true)
            }.sorted()

    /** The entry name for a member: the area in capitals and the id in lowercase hex, as the kernel names them. */
    fun entryName(path: String): String {
        val parts = path.split('/', limit = PARTS)
        return "${parts[0].uppercase()}/${parts[1].lowercase()}/${parts[2]}"
    }

    fun contentHash(entries: List<Entry>): String = combined(entries)

    /** No Xbox file is a clock, so this is [contentHash], except that a single file is its own hash. */
    fun identityHash(entries: List<Entry>): String = if (entries.size == 1) md5(entries[0].bytes) else combined(entries)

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

    /** The unit's files, refused whole when any lies outside [saveId]'s two folders. */
    fun read(
        unit: File,
        saveId: String,
    ): List<Entry> =
        ZipFile(unit).use { zip ->
            zip
                .entries()
                .toList()
                .filter { !it.isDirectory }
                .map { entry ->
                    val name = entry.name
                    val parts = name.split('/')
                    val inside = members(listOf(name), saveId).isNotEmpty() && parts.none { it == ".." || it == "." }
                    if (!inside) throw IOException("The save from RomM holds $name, which isn't this game's")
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
