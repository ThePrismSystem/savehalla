package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Tells a disc image from any other file with the extension `.bin` or `.gz`, which caches, firmware and
 * settings use too. A disc has the name of its file system, CD001, in sector 16 (ECMA-119, 8.4).
 */
internal object DiscImages {
    private val SHARED_EXTENSIONS = setOf("bin", "gz")
    private const val SECTOR = 16

    /** Where the name is with 2048 bytes a sector, and in raw sectors with the header of mode 1 or mode 2. */
    private val NAME_AT = listOf(SECTOR * 2048 + 1, SECTOR * 2352 + 16 + 1, SECTOR * 2352 + 24 + 1)
    private val NAME = "CD001".toByteArray()

    /** Whether the extension of [file] says too little, so its content has to tell. */
    fun isUnsure(file: File): Boolean = file.extension.lowercase() in SHARED_EXTENSIONS

    /** Whether [file] holds a disc. A file that can't be read throws. */
    fun holds(file: File): Boolean {
        val start =
            file.inputStream().buffered().use { input ->
                if (file.extension.equals("gz", ignoreCase = true)) unpackedStart(input) else input.start()
            }
        return NAME_AT.any { at -> start.size >= at + NAME.size && NAME.indices.all { start[at + it] == NAME[it] } }
    }

    /** What isn't really packed is no disc. */
    private fun unpackedStart(input: InputStream): ByteArray =
        try {
            GZIPInputStream(input).start()
        } catch (_: IOException) {
            ByteArray(0)
        }

    /** As much as the name needs. */
    private fun InputStream.start(): ByteArray = upTo(NAME_AT.max() + NAME.size)
}

/** The next [size] bytes, or fewer at the end. Android has readNBytes only from version 13. */
internal fun InputStream.upTo(size: Int): ByteArray {
    val bytes = ByteArray(size)
    var length = 0
    while (length < size) {
        val count = read(bytes, length, size - length)
        if (count < 0) break
        length += count
    }
    return bytes.copyOf(length)
}
