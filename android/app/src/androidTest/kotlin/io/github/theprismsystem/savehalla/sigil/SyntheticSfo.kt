package io.github.theprismsystem.savehalla.sigil

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes a PARAM.SFO holding [values] as UTF-8 strings, the way Sony's tools lay one out. */
object SyntheticSfo {
    private const val HEADER = 20
    private const val ENTRY = 16
    private const val UTF8 = 0x0204
    private const val VERSION = 0x0101
    private val MAGIC = byteArrayOf(0, 'P'.code.toByte(), 'S'.code.toByte(), 'F'.code.toByte())

    fun write(
        file: File,
        values: Map<String, String>,
    ) {
        val sorted = values.toSortedMap()
        val keys = ByteArrayOutputStream()
        val data = ByteArrayOutputStream()
        val index = ByteBuffer.allocate(ENTRY * sorted.size).order(ByteOrder.LITTLE_ENDIAN)
        sorted.forEach { (key, value) ->
            val bytes = value.toByteArray() + 0
            val room = (bytes.size + 3) / 4 * 4
            index.putShort(keys.size().toShort()).putShort(UTF8.toShort())
            index.putInt(bytes.size).putInt(room).putInt(data.size())
            keys.write(key.toByteArray() + 0)
            data.write(bytes + ByteArray(room - bytes.size))
        }
        while (keys.size() % 4 != 0) keys.write(0)
        val keyStart = HEADER + index.capacity()
        val header =
            ByteBuffer
                .allocate(HEADER)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put(MAGIC)
                .putInt(VERSION)
                .putInt(keyStart)
                .putInt(keyStart + keys.size())
                .putInt(sorted.size)
        file.parentFile?.mkdirs()
        file.writeBytes(header.array() + index.array() + keys.toByteArray() + data.toByteArray())
    }
}
