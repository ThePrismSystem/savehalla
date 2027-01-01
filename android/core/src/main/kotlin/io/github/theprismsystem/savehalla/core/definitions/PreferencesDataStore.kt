package io.github.theprismsystem.savehalla.core.definitions

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * An app's settings in Android's Preferences DataStore, a protobuf map from each name to a value. Files are read as
 * text all over, so one of these goes through with a character for each byte ([decode]).
 */
object PreferencesDataStore {
    private const val ENDING = ".preferences_pb"

    /** The text of the file [path] with these [bytes]. */
    fun decode(
        path: String,
        bytes: ByteArray,
    ): String = bytes.toString(if (File(path).name.endsWith(ENDING)) Charsets.ISO_8859_1 else Charsets.UTF_8)

    /** What each setting in a file's [text] holds: one value, or each of a set's. Fractions and bytes are left out. */
    fun read(text: String): Map<String, List<String>> =
        fields(text.toByteArray(Charsets.ISO_8859_1))
            .filter { it.number == 1 }
            .associate { entry ->
                val parts = fields(entry.bytes)
                text(parts.lastOrNull { it.number == 1 }) to
                    parts.lastOrNull { it.number == 2 }?.let { value(fields(it.bytes)) }.orEmpty()
            }

    private fun value(fields: List<Field>): List<String> {
        val field = fields.lastOrNull() ?: return emptyList()
        return when (field.number) {
            BOOLEAN -> listOf((field.whole != 0L).toString())
            INTEGER, LONG -> listOf(field.whole.toString())
            STRING -> listOf(text(field))
            STRING_SET -> fields(field.bytes).map(::text)
            else -> emptyList()
        }
    }

    private fun text(field: Field?): String = field?.bytes?.decodeToString().orEmpty()

    private class Field(
        val number: Int,
        val whole: Long = 0,
        val bytes: ByteArray = ByteArray(0),
    )

    private fun fields(message: ByteArray): List<Field> {
        val left = ByteBuffer.wrap(message)
        return buildList {
            while (left.hasRemaining()) {
                val tag = left.varint()
                val number = (tag ushr TYPE_BITS).toInt()
                add(
                    when ((tag and TYPE_MASK).toInt()) {
                        VARINT -> Field(number, whole = left.varint())
                        FIXED_64 -> Field(number, bytes = left.take(Long.SIZE_BYTES.toLong()))
                        LENGTH -> Field(number, bytes = left.take(left.varint()))
                        FIXED_32 -> Field(number, bytes = left.take(Int.SIZE_BYTES.toLong()))
                        else -> throw damaged()
                    },
                )
            }
        }
    }

    private fun ByteBuffer.varint(): Long {
        var value = 0L
        for (shift in 0 until Long.SIZE_BITS step VARINT_BITS) {
            val byte = take(1).single().toLong()
            value = value or ((byte and VARINT_MASK) shl shift)
            if (byte >= 0) return value
        }
        throw damaged()
    }

    private fun ByteBuffer.take(count: Long): ByteArray =
        if (count in 0..remaining()) ByteArray(count.toInt()).also(::get) else throw damaged()

    private fun damaged() = IOException("A DataStore settings file can't be read")

    private const val BOOLEAN = 1
    private const val INTEGER = 3
    private const val LONG = 4
    private const val STRING = 5
    private const val STRING_SET = 6

    private const val VARINT = 0
    private const val FIXED_64 = 1
    private const val LENGTH = 2
    private const val FIXED_32 = 5
    private const val TYPE_BITS = 3
    private const val TYPE_MASK = 7L
    private const val VARINT_BITS = 7
    private const val VARINT_MASK = 0x7FL
}
