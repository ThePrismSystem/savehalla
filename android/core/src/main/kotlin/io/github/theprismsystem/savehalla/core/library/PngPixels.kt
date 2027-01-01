package io.github.theprismsystem.savehalla.core.library

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Collections
import java.util.zip.InflaterInputStream
import java.util.zip.ZipException

/** Reads the pixels of a PNG picture without an image library, which Android and the JVM don't share. */
internal object PngPixels {
    /** Red, green, blue and alpha. */
    const val CHANNELS = 4

    private const val SIGNATURE = -0x76AFB1B8F2F5E5F6L
    private const val NONE = 0
    private const val LEFT = 1
    private const val UP = 2
    private const val BETWEEN = 3
    private const val LARGEST = 1 shl 20
    private const val EIGHT_BITS_RGBA = 0x08060000

    /** The pixels of a [width] by [height] picture, four bytes each. Null when [input] is no such picture. */
    fun read(
        input: InputStream,
        width: Int,
        height: Int,
    ): ByteArray? =
        try {
            DataInputStream(input)
                .takeIf { it.readLong() == SIGNATURE }
                ?.takeIf { isOf(chunk(it).bytes, width, height) }
                ?.let { data ->
                    val packed = InflaterInputStream(SequenceInputStream(Collections.enumeration(partsOf(data))))
                    DataInputStream(packed).use { rows(it, width * CHANNELS, height) }
                }
        } catch (_: EOFException) {
            null
        } catch (_: ZipException) {
            null
        }

    private fun partsOf(data: DataInputStream): List<InputStream> =
        generateSequence { chunk(data).takeIf { it.type != "IEND" } }
            .filter { it.type == "IDAT" }
            .map { it.bytes.inputStream() }
            .toList()

    private class Chunk(
        val type: String,
        val bytes: ByteArray,
    )

    private fun chunk(data: DataInputStream): Chunk {
        val size = data.readInt()
        if (size !in 0..LARGEST) throw IOException("The picture is damaged")
        val type = ByteArray(Int.SIZE_BYTES).also(data::readFully).decodeToString()
        val bytes = ByteArray(size).also(data::readFully)
        data.readInt()
        return Chunk(type, bytes)
    }

    private fun isOf(
        header: ByteArray,
        width: Int,
        height: Int,
    ): Boolean {
        val fields = DataInputStream(header.inputStream())
        return fields.readInt() == width &&
            fields.readInt() == height &&
            fields.readInt() == EIGHT_BITS_RGBA
    }

    /** Each row starts with how its bytes differ from those to the left of and above them. */
    private fun rows(
        data: DataInputStream,
        width: Int,
        height: Int,
    ): ByteArray {
        val all = ByteArray(width * height)
        val row = ByteArray(width)
        for (y in 0 until height) {
            val filter = data.readUnsignedByte()
            data.readFully(row)
            for (x in 0 until width) {
                val at = y * width + x

                fun near(
                    isThere: Boolean,
                    back: Int,
                ) = if (isThere) all[at - back].toUByte().toInt() else 0
                val left = near(x >= CHANNELS, CHANNELS)
                val up = near(y > 0, width)
                val corner = near(x >= CHANNELS && y > 0, width + CHANNELS)
                all[at] = (row[x] + guess(filter, left, up, corner)).toByte()
            }
        }
        return all
    }

    private fun guess(
        filter: Int,
        left: Int,
        up: Int,
        corner: Int,
    ): Int =
        when (filter) {
            NONE -> 0
            LEFT -> left
            UP -> up
            BETWEEN -> (left + up) / 2
            else -> listOf(left, up, corner).minBy { kotlin.math.abs(left + up - corner - it) }
        }
}
