package io.github.theprismsystem.savehalla.core.drive

import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.Deflater
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class XboxDriveTest {
    private val games = listOf("4D530004", "4D530064", "54540001")

    private fun ids(file: ReadAt) = XboxDrive(DiskImage.of(file)).gameIds()

    @Test
    fun aGameWithAFolderForSavesOrDataIsListed() {
        assertEquals(games, ids(SparseDrive.withGames()))
        assertEquals(emptyList(), ids(SparseDrive()))
    }

    @Test
    fun aDamagedDriveThrows() {
        val loop = SparseDrive.withGames().apply { link(3, 2) }
        repeat(SparseDrive.CLUSTER / 64) { loop.entry(3, it, SparseDrive.GONE, 9) }
        assertFailsWith<IOException> { ids(loop) }
        assertFailsWith<IOException> { ids(SparseDrive.withGames().apply { link(2, 0x7FFFFFFF) }) }
        assertFailsWith<IOException> { ids(SparseDrive.withGames().apply { write(SparseDrive.E, ByteArray(4)) }) }
        listOf(byteArrayOf(0, 0, 0, 0), byteArrayOf(0, 1, 0, 0)).forEach { sectors ->
            assertFailsWith<IOException> { ids(SparseDrive.withGames().apply { write(SparseDrive.E + 8, sectors) }) }
        }
        assertFailsWith<IOException> { ids(SparseDrive.withGames().apply { size = SparseDrive.E + 100 }) }
    }

    @Test
    fun aQcow2ImageIsReadAsTheDriveItHolds() {
        assertEquals(games, ids(Qcow2File(SparseDrive.withGames())))
        assertEquals(games, ids(Qcow2File(SparseDrive.withGames(), packed = true)))
        val image = DiskImage.of(Qcow2File(SparseDrive.withGames()))
        // Over the end of a cluster, from one that was never written.
        assertContentEquals(ByteArray(4) + "FATX".toByteArray(), image.read(SparseDrive.E - 4, 8))
        assertContentEquals(ByteArray(8), image.read(0, 8))
        // The form before has no features.
        assertEquals(games, ids(Qcow2File(SparseDrive.withGames(), change = mapOf(7 to 2, 79 to 1))))
    }

    @Test
    fun aQcow2ImageOfAnUnknownFormThrows() {
        // A file it is based on, encryption, and a feature that changes how it is read.
        listOf(15, 35, 79).forEach { at ->
            assertFailsWith<IOException>("$at") { ids(Qcow2File(SparseDrive.withGames(), change = mapOf(at to 1))) }
        }
        listOf(8, 22).forEach { bits ->
            assertFailsWith<IOException>(
                "$bits",
            ) { ids(Qcow2File(SparseDrive.withGames(), change = mapOf(23 to bits))) }
        }
        assertFailsWith<IOException> { ids(Qcow2File(SparseDrive.withGames(), change = mapOf(39 to 1))) }
        assertFailsWith<IOException> { ids(Qcow2File(SparseDrive.withGames(), packed = true, damaged = true)) }
    }
}

/** [drive] as a qcow2 image, made for each read: a header, one table of tables, then a table and a cluster for each. */
private class Qcow2File(
    private val drive: SparseDrive,
    private val packed: Boolean = false,
    private val damaged: Boolean = false,
    change: Map<Int, Int> = emptyMap(),
) : ReadAt {
    private val parts = mutableMapOf<Long, ByteArray>()
    private var end = 3L * SIZE

    init {
        val head = ByteBuffer.allocate(SIZE)
        head.putInt(0, 0x514649FB).putInt(4, 3).putInt(20, 16)
        head.putLong(24, drive.size).putInt(36, 64).putLong(40, SIZE.toLong())
        change.forEach { (at, byte) -> head.put(at, byte.toByte()) }
        parts[0] = head.array()
        val first = ByteBuffer.allocate(SIZE)
        parts[SIZE.toLong()] = first.array()
        val from = SparseDrive.E / SIZE
        (from until from + CLUSTERS).groupBy { it / PER_TABLE }.forEach { (table, clusters) ->
            val second = ByteBuffer.allocate(SIZE)
            clusters.forEach { second.putLong((it % PER_TABLE * 8).toInt(), entry(drive.read(it * SIZE, SIZE))) }
            first.putLong((table * 8).toInt(), add(second.array()) or USED)
        }
    }

    private fun add(bytes: ByteArray): Long = end.also { parts[it] = bytes.copyOf(SIZE) }.also { end += SIZE }

    private fun entry(bytes: ByteArray): Long =
        when {
            bytes.all { it.toInt() == 0 } -> 1
            packed -> deflated(bytes)
            else -> add(bytes) or USED
        }

    private fun deflated(bytes: ByteArray): Long {
        val out = ByteArray(SIZE * 2)
        val deflater = Deflater(Deflater.BEST_SPEED, true)
        deflater.setInput(bytes)
        deflater.finish()
        val length = deflater.deflate(out)
        deflater.end()
        if (damaged) out.fill(-1)
        return (1L shl 62) or ((length - 1L) / 512 shl 54) or add(out)
    }

    override fun read(
        at: Long,
        length: Int,
    ): ByteArray {
        val start = at / SIZE * SIZE
        val bytes = parts[start] ?: ByteArray(SIZE)
        return bytes.copyOfRange((at - start).toInt(), (at - start).toInt() + length)
    }

    private companion object {
        const val SIZE = 65536
        const val PER_TABLE = SIZE / 8L
        const val USED = 1L shl 63
        const val CLUSTERS = 40
    }
}
