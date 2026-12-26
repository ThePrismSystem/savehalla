package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.library.ZippedGame
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

/**
 * Jazzer's target for a 7z from the player's game folders: any bytes hold one game, or none, or fail with
 * an IOException. Its checksums are made right first, or almost every input would stop at them.
 */
object GameArchiveFuzzer {
    private const val LIMIT = 1L shl 20
    private const val START = 32
    private const val START_CRC = 8
    private const val START_FIELDS = 12
    private const val HEADER_AT = 12
    private const val HEADER_SIZE = 20
    private const val HEADER_CRC = 28
    private val file = File.createTempFile("game", ".7z").apply { deleteOnExit() }

    @JvmStatic
    fun fuzzerTestOneInput(input: ByteArray) {
        file.writeBytes(withChecksums(input))
        try {
            ZippedGame.find(file, setOf("gba"))?.unpacked(LIMIT) { copy ->
                check(copy.length() <= LIMIT) { "unpacked more than the limit" }
            }
        } catch (_: IOException) {
            // What the scan leaves the game out for.
        }
    }

    /** [input] with the CRC of its header, and of the fields that say where that is, worked out again. */
    private fun withChecksums(input: ByteArray): ByteArray {
        if (input.size <= START) return input
        val bytes = input.copyOf()
        val fields = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val at = fields.getLong(HEADER_AT)
        val size = fields.getLong(HEADER_SIZE)
        val room = (bytes.size - START).toLong()
        if (at in 0..room && size in 0..room - at) {
            fields.putInt(HEADER_CRC, crc(bytes, START + at.toInt(), size.toInt()))
        }
        fields.putInt(START_CRC, crc(bytes, START_FIELDS, START - START_FIELDS))
        return bytes
    }

    private fun crc(
        bytes: ByteArray,
        from: Int,
        size: Int,
    ) = CRC32().apply { update(bytes, from, size) }.value.toInt()
}
