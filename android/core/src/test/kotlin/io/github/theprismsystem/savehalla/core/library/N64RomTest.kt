package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class N64RomTest {
    private val dir = Files.createTempDirectory("n64").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun read(bytes: ByteArray): N64Rom? = N64Rom.read(File(dir, "game").apply { writeBytes(bytes) })

    private fun hash(
        kind: String,
        bytes: ByteArray,
    ) = FileHasher.hex(MessageDigest.getInstance(kind).digest(bytes))

    private fun ByteArray.turned(by: Int) =
        toList().chunked(by).flatMap { if (it.size == by) it.reversed() else it }.toByteArray()

    @Test
    fun aGameHasOneNameInEachByteOrder() {
        val rom = n64Rom("SUPER MARIO 64")
        val expected = N64Rom("SUPER MARIO 64", hash("MD5", rom), hash("SHA-256", rom))
        listOf(1, 2, 4).forEach { assertEquals(expected, read(rom.turned(it)), "$it") }
        assertEquals("SUPER MARIO 64-${hash("SHA-256", rom).uppercase()}", expected.saveName)
        assertEquals("SUPER MARIO 64 (unknown rom)", expected.goodName)
    }

    @Test
    fun aGameLargerThanOneReadIsHashedWhole() {
        val rom = n64Rom("BIG", size = (1 shl 20) + 6)
        listOf(1, 2).forEach { assertEquals(hash("SHA-256", rom), read(rom.turned(it))?.sha256, "$it") }
        // Its last two bytes are no whole word, and stay as they are.
        assertEquals(hash("SHA-256", rom), read(rom.turned(4))?.sha256)
    }

    @Test
    fun theNameHasOnlyWhatGopher64Keeps() {
        assertEquals("Banjo-Kazooie_2", read(n64Rom("Banjo-Kazooie_2!:"))?.name)
        assertEquals("NSM", read(n64Rom(""))?.name)
        // Japanese names are in an encoding of their own.
        assertEquals("NSM", read(n64Rom("").also { it[0x20] = 0xB1.toByte() })?.name)
        assertEquals("UNK", read(n64Rom("", id = "N"))?.name)
        assertNull(read(n64Rom("").also { it[0x3B] = 0xB1.toByte() }))
    }

    @Test
    fun anotherFileIsNoN64Game() {
        assertNull(read(ByteArray(0)))
        assertNull(read("disc of another system".toByteArray()))
        assertNull(read(n64Rom("SHORT").copyOf(0x30)))
    }

    @Test
    fun aSaveHasANameOnTheDeviceAndOneForSigil() {
        val rom = N64Rom("ZELDA", "0123456789abcdef", "ab".repeat(32))
        val onDevice = "ZELDA-${"AB".repeat(32)}"
        assertEquals("ZELDA-01234567.eep", rom.forSigil("$onDevice.eep"))
        assertEquals("$onDevice.eep", rom.onDevice("ZELDA-01234567.eep"))
        assertEquals("/a/saves/$onDevice.sra", rom.onDevice("/a/saves/ZELDA-01234567.sra"))
        assertEquals("MARIO-89.eep", rom.forSigil("MARIO-89.eep"))
        assertEquals("ZELDA-012345678.eep", rom.onDevice("ZELDA-012345678.eep"))
    }

    @Test
    fun onlySramAndFlashAreTurnedAround() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5, 6)
        listOf("a.sra", "a.fla").forEach {
            assertContentEquals(byteArrayOf(4, 3, 2, 1, 5, 6), N64Rom.turnedForSigil(it, bytes), it)
        }
        listOf("a.eep", "a.mpk").forEach { assertContentEquals(bytes, N64Rom.turnedForSigil(it, bytes), it) }
    }
}

/** A small game in the order the console reads it, with this [name] in its header. */
internal fun n64Rom(
    name: String,
    id: String = "NSM",
    size: Int = 64,
): ByteArray {
    val rom = ByteArray(size) { if (it < 0x40) 0 else it.toByte() }
    byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40).copyInto(rom)
    name.toByteArray().copyInto(rom, 0x20)
    id.toByteArray().copyInto(rom, 0x3B)
    return rom
}
