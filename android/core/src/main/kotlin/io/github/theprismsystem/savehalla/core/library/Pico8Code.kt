package io.github.theprismsystem.savehalla.core.library

import java.io.IOException

/** The code of a PICO-8 cart as text, which a picture has packed in one of two ways or plain. */
internal object Pico8Code {
    private const val HEADER = 8
    private val NEW = byteArrayOf(0, 'p'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte())
    private val OLD = byteArrayOf(':'.code.toByte(), 'c'.code.toByte(), ':'.code.toByte(), 0)

    fun read(code: ByteArray): String =
        when {
            code.startsWith(NEW) -> unpacked(code)
            code.startsWith(OLD) -> unpackedOld(code)
            else -> text(code.takeWhile { it != 0.toByte() }.toByteArray())
        }

    private fun ByteArray.startsWith(start: ByteArray) = start.indices.all { this[it] == start[it] }

    /** PICO-8's own letters are above ASCII, and no save has one in its name. */
    private fun text(bytes: ByteArray) = bytes.toString(Charsets.ISO_8859_1)

    private fun unsigned(byte: Byte) = byte.toInt() and BYTE - 1

    /** How many letters the code has, which both packed forms say after their first four bytes. */
    private fun sizeOf(code: ByteArray) = unsigned(code[NEW.size]) * BYTE + unsigned(code[NEW.size + 1])

    /** Code as PICO-8 packs it since 0.2.0: letters by how lately they were used, and copies of what came before. */
    private fun unpacked(code: ByteArray): String {
        val bits = Bits(code, HEADER)
        val letters = MutableList(BYTE) { it.toByte() }
        val out = Output(sizeOf(code))
        while (!out.isFull) {
            if (bits.next(1) == 1) out.add(letter(bits, letters)) else copy(bits, out)
        }
        return text(out.bytes())
    }

    private fun letter(
        bits: Bits,
        letters: MutableList<Byte>,
    ): Byte {
        var extra = 0
        while (bits.next(1) == 1) extra++
        val place = if (extra > MOST_EXTRA) BYTE else bits.next(LETTER + extra) + (((1 shl extra) - 1) shl LETTER)
        if (place >= BYTE) throw damaged()
        letters.add(0, letters.removeAt(place))
        return letters[0]
    }

    private fun copy(
        bits: Bits,
        out: Output,
    ) {
        val width =
            when {
                bits.next(1) == 0 -> FAR
                bits.next(1) == 0 -> MIDDLE
                else -> NEAR
            }
        val back = bits.next(width) + 1
        if (width == MIDDLE && back == 1) plain(bits, out) else out.copy(back, bits.length())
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

    /** Code as PICO-8 packed it before 0.2.0. */
    private fun unpackedOld(code: ByteArray): String {
        val out = Output(sizeOf(code))
        var at = HEADER
        while (!out.isFull && at + 1 < code.size) {
            val byte = unsigned(code[at++])
            when {
                byte == 0 -> out.add(code[at++])
                byte < OLD_LETTERS.length -> out.add(OLD_LETTERS[byte].code.toByte())
                else -> {
                    val next = unsigned(code[at++])
                    out.copy((byte - OLD_LETTERS.length) * HALF + next % HALF, next / HALF + 2)
                }
            }
        }
        return text(out.bytes())
    }

    private class Bits(
        private val bytes: ByteArray,
        start: Int,
    ) {
        private var at = start * Byte.SIZE_BITS

        /** The next [count] bits, the lowest first. */
        fun next(count: Int): Int {
            if (at + count > bytes.size * Byte.SIZE_BITS) throw damaged()
            return (0 until count).sumOf { i ->
                val bit = at++
                ((bytes[bit / Byte.SIZE_BITS].toInt() shr (bit % Byte.SIZE_BITS)) and 1) shl i
            }
        }

        /** The length of a copy. */
        fun length(): Int {
            var length = SHORTEST
            do {
                val more = next(LENGTH)
                length += more
            } while (more == LENGTH_GOES_ON)
            return length
        }
    }

    /** At most [limit] bytes. What would go beyond is the end of a copy or of plain text. */
    private class Output(
        private val limit: Int,
    ) {
        private val held = ByteArray(limit)
        private var size = 0
        val isFull get() = size == limit

        fun add(byte: Byte) {
            if (!isFull) held[size++] = byte
        }

        fun copy(
            back: Int,
            length: Int,
        ) {
            if (back !in 1..size) throw damaged()
            repeat(length) { add(held[size - back]) }
        }

        fun bytes() = held.copyOf(size)
    }

    private const val OLD_LETTERS = "#\n 0123456789abcdefghijklmnopqrstuvwxyz!#%(){}[]<>+=/*:;.,~_"
    private const val BYTE = 256
    private const val HALF = 16

    /** How many bits the fewest letters take, and what can come on top. */
    private const val LETTER = 4
    private const val MOST_EXTRA = 4

    /** How many bits say how far back a copy is from. */
    private const val FAR = 15
    private const val MIDDLE = 10
    private const val NEAR = 5

    /** The length of a copy, in groups of bits of which the last isn't full. */
    private const val SHORTEST = 3
    private const val LENGTH = 3
    private const val LENGTH_GOES_ON = 7
}

private fun damaged() = IOException("The cart's code is damaged")
