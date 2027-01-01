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
    private const val LARGEST = 1 shl 20
    private const val EIGHT_BITS_RGBA = 0x0806000000L

    /** The pixels of a [width] by [height] picture, four bytes each. Null when [input] is no such picture. */
    fun read(
        input: InputStream,
        width: Int,
        height: Int,
    ): ByteArray? {
        val data = DataInputStream(input)
        return try {
            if (data.readLong() != SIGNATURE) return null
            val header = chunk(data)
            val parts = mutableListOf<InputStream>()
            if (header.type != "IHDR" || !isOf(header.bytes, width, height)) return null
            while (true) {
                val next = chunk(data)
                if (next.type == "IEND") break
                if (next.type == "IDAT") parts += next.bytes.inputStream()
            }
            val packed = InflaterInputStream(SequenceInputStream(Collections.enumeration(parts)))
            DataInputStream(packed).use { rows(it, width * CHANNELS, height) }
        } catch (_: EOFException) {
            null
        } catch (_: ZipException) {
            null
        }
    }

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
            (0 until 5).fold(0L) { all, _ -> (all shl Byte.SIZE_BITS) or fields.readUnsignedByte().toLong() } ==
            EIGHT_BITS_RGBA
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
                val left = if (x < CHANNELS) 0 else all[at - CHANNELS].toInt() and 0xFF
                val up = if (y == 0) 0 else all[at - width].toInt() and 0xFF
                val corner = if (x < CHANNELS || y == 0) 0 else all[at - width - CHANNELS].toInt() and 0xFF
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
            0 -> 0
            1 -> left
            2 -> up
            3 -> (left + up) / 2
            else -> listOf(left, up, corner).minBy { kotlin.math.abs(left + up - corner - it) }
        }
}
