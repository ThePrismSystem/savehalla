package io.github.theprismsystem.savehalla.core.definitions

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals

/** A `gamelist.cache` as NetherSX2 v2.2n-4248 writes it, with [games] as serial to CRC. */
internal fun netherSx2Cache(vararg games: Pair<String, Int>): ByteArray {
    val out = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)
    val text = { value: String -> out.putInt(value.length).put(value.toByteArray()) }
    out.put("GLCE".toByteArray()).putInt(32)
    games.forEach { (serial, crc) ->
        listOf("content://games/$serial.iso", serial, "A game").forEach { text(it) }
        out.put(0).put(6).putLong(3_484_385_280)
        out.putLong(1_765_000_000).putInt(crc).put(5)
    }
    return out.array().copyOf(out.position())
}

class NetherSx2GamesTest {
    private val cache = netherSx2Cache("SLUS-21577" to 0x43598BF3, "SLUS-21267" to 0x00270F8C)

    @Test
    fun givesEachCrcItsSerial() =
        assertEquals(mapOf("43598BF3" to "SLUS-21577", "00270F8C" to "SLUS-21267"), NetherSx2Games.serials(cache))

    @Test
    fun keepsTheGamesBeforeADamagedEntry() {
        assertEquals(mapOf("43598BF3" to "SLUS-21577"), NetherSx2Games.serials(cache.copyOf(cache.size - 3)))
        val negative = netherSx2Cache() + byteArrayOf(-1, -1, -1, -1)
        assertEquals(emptyMap(), NetherSx2Games.serials(negative))
    }

    @Test
    fun readsNothingFromAnotherFile() {
        assertEquals(emptyMap(), NetherSx2Games.serials(ByteArray(0)))
        assertEquals(emptyMap(), NetherSx2Games.serials("another file".toByteArray()))
    }

    @Test
    fun namesOnlyTheFilesOfListedGames() {
        val files = mapOf("43598bf3.ini" to "a", "11111111.ini" to "b", "SLES-50001_12345678.ini" to "c")
        assertEquals(
            mapOf("SLUS-21577_43598bf3.ini" to "a", "11111111.ini" to "b", "SLES-50001_12345678.ini" to "c"),
            NetherSx2Games.named(files, NetherSx2Games.serials(cache)),
        )
    }
}
