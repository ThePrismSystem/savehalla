package io.github.theprismsystem.savehalla.core.library

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class Pico8CartTest {
    private val dir = Files.createTempDirectory("carts").toFile()

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    private fun text(code: String) = Pico8Cart.saveName(File(dir, "a.p8").apply { writeText(code) })

    private fun picture(
        code: ByteArray,
        filter: Int = 0,
        width: Int = 160,
    ) = File(dir, "a.p8.png").apply { writeBytes(png(code, filter, width)) }

    private fun named(
        code: ByteArray,
        filter: Int = 0,
    ) = Pico8Cart.saveName(picture(code, filter))

    @Test
    fun theCodeNamesTheSave() {
        assertEquals("my_game-1", text("__lua__\nfunction _init()\n cartdata(\"my_game-1\")\nend"))
        assertEquals("short", text("cartdata'short'"))
        assertEquals("spaced", text("cartdata ( 'spaced' )"))
        assertNull(text("x=1"))
        assertNull(text("mycartdata('no')"))
        assertNull(text("cartdata('../x')"))
        assertNull(text("cartdata(name)"))
        assertEquals("own", text("-- was cartdata('old')\n// cartdata('old')\n--[[ cartdata('old')\n]]cartdata('own')"))
        assertEquals("own", text("print('-- it\\'s')cartdata('own')"))
        assertNull(text("print(\"cartdata('no')\")"))
        assertNull(Pico8Cart.saveName(File(dir, "b.p8").apply { writeBytes(ByteArray((4 shl 20) + 1)) }))
    }

    @Test
    fun aPictureHasTheCodeAsItIs() {
        (0..4).forEach { filter -> assertEquals("plain", named("cartdata('plain')".encodeToByteArray(), filter)) }
    }

    @Test
    fun aPictureHasTheCodeInTheOldPackedForm() {
        // "cartdata('dada')" with its second "da" copied from two back, and a quote as a byte of its own.
        val quote = byteArrayOf(0, '\''.code.toByte())
        val start = "cartdata".map(::old).toByteArray() + old('(') + quote + old('d') + old('a')
        val copy = byteArrayOf(0x3c, 0x02)
        assertEquals("dada", named(OLD_HEAD + short(16) + short(0) + start + copy + quote + old(')')))
    }

    @Test
    fun aPictureHasTheCodeInTheNewPackedForm() {
        val code = "cartdata('dada') -- dada and \u0083"
        val bits = Packer().apply { code.forEach { letter(it.code) } }
        assertEquals("dada", named(NEW_HEAD + short(code.length) + short(0) + bits.bytes()))
        val copied =
            Packer().apply {
                "cartdata('da".forEach { letter(it.code) }
                copy(back = 2, length = 3, width = 5)
                copy(back = 5, length = 3, width = 10)
                copy(back = 9, length = 11, width = 15)
                plain("')")
            }
        // Each copy can run on into what it has just written: cartdata('dadaddad'dadaddad'd')
        assertEquals("dadaddad", named(NEW_HEAD + short(31) + short(0) + copied.bytes()))
        val simple =
            Packer().apply {
                "cartdata('abcabc".forEach { letter(it.code) }
                copy(back = 3, length = 10, width = 5)
                plain("')")
            }
        assertEquals("abcabcabcabcabca", named(NEW_HEAD + short(28) + short(0) + simple.bytes()))
    }

    @Test
    fun damagedCodeIsRefused() {
        val back = Packer().apply { copy(back = 2, length = 3, width = 5) }
        assertFailsWith<IOException> { named(NEW_HEAD + short(9) + short(0) + back.bytes()) }
        val far = Packer().apply { repeat(20) { bit(1) } }
        assertFailsWith<IOException> { named(NEW_HEAD + short(9) + short(0) + far.bytes()) }
        val noEnd = NEW_HEAD + short(65_535) + short(0)
        assertFailsWith<IOException> { named(noEnd + ByteArray(CODE_SIZE - noEnd.size) { 0x55 }) }
    }

    @Test
    fun otherPicturesAreNoCarts() {
        assertNull(Pico8Cart.saveName(picture("cartdata('a')".encodeToByteArray(), width = 128)))
        val cart = picture("cartdata('a')".encodeToByteArray()).readBytes()
        val file = File(dir, "b.p8.png")
        listOf(byteArrayOf(), "no picture at all".encodeToByteArray(), cart.copyOf(cart.size / 2), cart.copyOf(20))
            .forEach { assertNull(Pico8Cart.saveName(file.apply { writeBytes(it) })) }
        // Pixels that aren't packed as they should be.
        val broken = cart.copyOf().also { bytes -> (54..73).forEach { bytes[it] = -1 } }
        assertNull(Pico8Cart.saveName(file.apply { writeBytes(broken) }))
    }

    @Test
    fun aPartOfAPictureLargerThanAnyIsRefused() {
        val cart = picture("x".encodeToByteArray()).readBytes()
        cart[8] = 0x7f
        assertFailsWith<IOException> { Pico8Cart.saveName(File(dir, "c.p8.png").apply { writeBytes(cart) }) }
    }

    @Test
    fun onlyPico8GamesAreReadAsCarts() {
        val inner =
            object : GameIdentifier {
                override val version = "1"

                override fun identify(
                    path: String,
                    platform: String?,
                ) = GameIdentity("gba", "AMCE", "AMCE", "AMCE", 0)
            }
        val carts = CartIdentifier(inner)
        val cart = File(dir, "a.p8").apply { writeText("cartdata('a1')") }
        assertEquals(GameIdentity("pico", "a1", "a1", "a1", 0), carts.identify(cart.path, "pico"))
        assertEquals("AMCE", carts.identify(cart.path, "gba")?.titleId)
        assertNull(carts.identify(cart.apply { writeText("x") }.path, "pico"))
        assertEquals("1+carts1", carts.version)
    }

    @Test
    fun theEndingOfACartInAPictureIsTwo() {
        assertEquals("p8.png", File("/a/Celeste.P8.PNG").ending)
        assertEquals("png", File("/a/p8.png").ending)
        assertEquals("iso", File("/a/b.ISO").ending)
    }

    /** Writes code as PICO-8 packs it now. */
    private class Packer {
        private val bits = mutableListOf<Int>()
        private val letters = MutableList(256) { it }

        fun bit(value: Int) {
            bits += value
        }

        private fun number(
            value: Int,
            width: Int,
        ) = repeat(width) { bit((value shr it) and 1) }

        fun letter(code: Int) {
            val place = letters.indexOf(code)
            letters.add(0, letters.removeAt(place))
            val extra = (0..4).first { place < ((2 shl it) - 1) shl 4 }
            bit(1)
            repeat(extra) { bit(1) }
            bit(0)
            number(place - (((1 shl extra) - 1) shl 4), 4 + extra)
        }

        fun copy(
            back: Int,
            length: Int,
            width: Int,
        ) {
            bit(0)
            if (width == 15) bit(0) else bit(1)
            if (width == 10) {
                bit(0)
            } else if (width == 5) {
                bit(1)
            }
            number(back - 1, width)
            var rest = length - 3
            while (rest >= 7) {
                number(7, 3)
                rest -= 7
            }
            number(rest, 3)
        }

        fun plain(text: String) {
            bit(0)
            bit(1)
            bit(0)
            number(0, 10)
            text.forEach { number(it.code, 8) }
            number(0, 8)
        }

        fun bytes() =
            bits
                .chunked(8)
                .map { byte -> byte.withIndex().sumOf { (i, bit) -> bit shl i }.toByte() }
                .toByteArray()
    }

    private companion object {
        const val CODE_AT = 0x4300
        const val CODE_SIZE = 0x3d00
        val OLD_HEAD = ":c:".encodeToByteArray() + 0
        val NEW_HEAD = byteArrayOf(0) + "pxa".encodeToByteArray()

        fun short(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())

        /** The place of [letter] in PICO-8's list of the letters that code has most. */
        fun old(letter: Char) =
            ("#\n 0123456789abcdefghijklmnopqrstuvwxyz!#%(){}[]<>+=/*:;.,~_".indexOf(letter)).toByte()

        private fun packed(
            pixels: ByteArray,
            row: Int,
            filter: Int,
        ): ByteArray {
            fun at(
                x: Int,
                y: Int,
            ) = if (x < 0 || y < 0) 0 else pixels[y * row + x].toInt() and 255
            val rows =
                (0 until 205).flatMap { y ->
                    listOf(filter) +
                        (0 until row).map { x ->
                            val (left, up, corner) = listOf(at(x - 4, y), at(x, y - 1), at(x - 4, y - 1))
                            val near = listOf(left, up, corner).minBy { kotlin.math.abs(left + up - corner - it) }
                            at(x, y) - listOf(0, left, up, (left + up) / 2, near)[filter]
                        }
                }
            val out = ByteArrayOutputStream()
            DeflaterOutputStream(out, Deflater(1)).use { it.write(rows.map(Int::toByte).toByteArray()) }
            return out.toByteArray()
        }

        /** A cart's picture with [code], its rows written with [filter]. */
        fun png(
            code: ByteArray,
            filter: Int,
            width: Int,
        ): ByteArray {
            val cart = ByteArray(width * 205).also { code.copyInto(it, CODE_AT) }
            val pixels =
                ByteArray(cart.size * 4) { i ->
                    val shift = mapOf(0 to 4, 1 to 2, 2 to 0, 3 to 6).getValue(i % 4)
                    (0x40 + i % 7 * 4 + ((cart[i / 4].toInt() shr shift) and 3)).toByte()
                }
            val packed = packed(pixels, width * 4, filter)
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))

                fun chunk(
                    type: String,
                    data: ByteArray,
                ) {
                    out.writeInt(data.size)
                    out.writeBytes(type)
                    out.write(data)
                    out.writeInt(0)
                }
                chunk("IHDR", byteArrayOf(0, 0, 0, width.toByte(), 0, 0, 0, 205.toByte(), 8, 6, 0, 0, 0))
                chunk("tEXt", byteArrayOf(1))
                chunk("IDAT", packed.copyOf(packed.size / 2))
                chunk("IDAT", packed.copyOfRange(packed.size / 2, packed.size))
                chunk("IEND", byteArrayOf())
            }
            return bytes.toByteArray()
        }
    }
}
