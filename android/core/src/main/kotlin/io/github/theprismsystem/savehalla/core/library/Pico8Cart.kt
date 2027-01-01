package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.io.IOException

/**
 * Reads a PICO-8 cart for the name of its save. The cart's own code gives it, by `cartdata("name")`, and PICO-8 keeps
 * the save in `<name>.p8d.txt`. A `.p8` file has the code as text. A `.p8.png` picture has it in the low two bits of
 * each colour, packed in one of two ways or plain.
 */
internal object Pico8Cart {
    private const val WIDTH = 160
    private const val HEIGHT = 205
    private const val CODE_AT = 0x4300
    private const val CODE_END = 0x8000
    private const val HEADER = 8
    private const val LARGEST_TEXT = 4 shl 20
    private val CALL = Regex("""\bcartdata\s*\(?\s*(["'])([A-Za-z0-9_-]{1,64})\1""")
    private val NEW = byteArrayOf(0, 'p'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte())
    private val OLD = byteArrayOf(':'.code.toByte(), 'c'.code.toByte(), ':'.code.toByte(), 0)

    /** The name of the save of the cart in [file]. Null when it saves nothing, or is no cart. */
    fun saveName(file: File): String? {
        val code = if (file.extension.equals("png", ignoreCase = true)) codeIn(file) else textOf(file)
        return code?.let(CALL::find)?.groupValues?.get(2)
    }

    private fun textOf(file: File): String? = file.takeIf { it.length() <= LARGEST_TEXT }?.readText()

    private fun codeIn(file: File): String? {
        val pixels = file.inputStream().buffered().use { PngPixels.read(it, WIDTH, HEIGHT) } ?: return null
        val code = ByteArray(CODE_END - CODE_AT) { i -> byteAt(pixels, (CODE_AT + i) * PngPixels.CHANNELS) }
        return when {
            code.startsWith(NEW) -> unpacked(code)
            code.startsWith(OLD) -> unpackedOld(code)
            else -> text(code.takeWhile { it != 0.toByte() }.toByteArray())
        }
    }

    /** The byte in the pixel at [at]: two bits each of blue, green, red and alpha, the lowest first. */
    private fun byteAt(
        pixels: ByteArray,
        at: Int,
    ): Byte {
        fun low(channel: Int) = pixels[at + channel].toInt() and LOW_TWO
        return ((low(ALPHA) shl 6) or (low(RED) shl 4) or (low(GREEN) shl 2) or low(BLUE)).toByte()
    }

    private fun ByteArray.startsWith(start: ByteArray) = start.indices.all { this[it] == start[it] }

    /** PICO-8's own letters are above ASCII, and no save has one in its name. */
    private fun text(bytes: ByteArray) = bytes.toString(Charsets.ISO_8859_1)

    /** Code as PICO-8 packs it since 0.2.0: letters by how lately they were used, and copies of what came before. */
    private fun unpacked(code: ByteArray): String {
        val size = code.short(NEW.size)
        val bits = Bits(code, HEADER)
        val letters = MutableList(BYTE) { it.toByte() }
        val out = Output(size)
        while (out.size < size) {
            if (bits.next(1) == 1) {
                var extra = 0
                while (bits.next(1) == 1) extra++
                if (extra > MOST_EXTRA) throw IOException(DAMAGED)
                val place = bits.next(LETTER_BITS + extra) + (((1 shl extra) - 1) shl LETTER_BITS)
                if (place >= BYTE) throw IOException(DAMAGED)
                letters.add(0, letters.removeAt(place))
                out.add(letters[0])
            } else {
                val width = if (bits.next(1) == 0) FAR else if (bits.next(1) == 0) MIDDLE else NEAR
                val back = bits.next(width) + 1
                if (width == MIDDLE && back == 1) plain(bits, out) else out.copy(back, length(bits))
            }
        }
        return text(out.bytes())
    }

    private fun plain(
        bits: Bits,
        out: Output,
    ) {
        while (true) {
            val letter = bits.next(Byte.SIZE_BITS)
            if (letter == 0) return
            out.add(letter.toByte())
        }
    }

    private fun length(bits: Bits): Int {
        var length = SHORTEST
        do {
            val more = bits.next(LENGTH_BITS)
            length += more
        } while (more == LENGTH_GOES_ON)
        return length
    }

    /** Code as PICO-8 packed it before 0.2.0. */
    private fun unpackedOld(code: ByteArray): String {
        val size = code.short(OLD.size)
        val out = Output(size)
        var at = HEADER
        while (out.size < size && at + 1 < code.size) {
            val byte = code[at++].toInt() and 0xFF
            when {
                byte == 0 -> out.add(code[at++])
                byte < OLD_LETTERS.length -> out.add(OLD_LETTERS[byte].code.toByte())
                else -> {
                    val next = code[at++].toInt() and 0xFF
                    out.copy((byte - OLD_LETTERS.length) * 16 + next % 16, next / 16 + 2)
                }
            }
        }
        return text(out.bytes())
    }

    private fun ByteArray.short(at: Int) = ((this[at].toInt() and 0xFF) shl Byte.SIZE_BITS) or (this[at + 1].toInt() and 0xFF)

    private class Bits(
        private val bytes: ByteArray,
        start: Int,
    ) {
        private var at = start * Byte.SIZE_BITS

        /** The next [count] bits, the lowest first. */
        fun next(count: Int): Int {
            if (at + count > bytes.size * Byte.SIZE_BITS) throw IOException(DAMAGED)
            return (0 until count).sumOf { i ->
                val bit = at++
                ((bytes[bit / Byte.SIZE_BITS].toInt() shr (bit % Byte.SIZE_BITS)) and 1) shl i
            }
        }
    }

    private class Output(
        private val limit: Int,
    ) {
        private val held = ByteArray(limit)
        var size = 0
            private set

        fun add(byte: Byte) {
            if (size >= limit) throw IOException(DAMAGED)
            held[size++] = byte
        }

        fun copy(
            back: Int,
            length: Int,
        ) {
            if (back !in 1..size) throw IOException(DAMAGED)
            repeat(minOf(length, limit - size)) { add(held[size - back]) }
        }

        fun bytes() = held.copyOf(size)
    }

    private const val DAMAGED = "The cart's code is damaged"
    private const val OLD_LETTERS = "#\n 0123456789abcdefghijklmnopqrstuvwxyz!#%(){}[]<>+=/*:;.,~_"
    private const val LOW_TWO = 3
    private const val RED = 0
    private const val GREEN = 1
    private const val BLUE = 2
    private const val ALPHA = 3
    private const val BYTE = 256
    private const val LETTER_BITS = 4
    private const val MOST_EXTRA = 4
    private const val FAR = 15
    private const val MIDDLE = 10
    private const val NEAR = 5
    private const val SHORTEST = 3
    private const val LENGTH_BITS = 3
    private const val LENGTH_GOES_ON = 7
}

/** [inner], and the games it doesn't know: PICO-8 carts, whose ID is the name of their save. */
class CartIdentifier(
    private val inner: GameIdentifier,
) : GameIdentifier {
    override val version: String get() = "${inner.version}+carts1"

    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? =
        if (platform == PICO_8) {
            Pico8Cart.saveName(File(path))?.let { GameIdentity(PICO_8, it, it, it, 0) }
        } else {
            inner.identify(path, platform)
        }

    companion object {
        const val PICO_8 = "pico"
    }
}
