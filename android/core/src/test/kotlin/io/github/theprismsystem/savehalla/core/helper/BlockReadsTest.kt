package io.github.theprismsystem.savehalla.core.helper

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BlockReadsTest {
    private val fetches = mutableListOf<Pair<Long, Int>>()

    private fun reads(
        file: ByteArray,
        size: Long = file.size.toLong(),
    ) = BlockReads("/card", size) { position, length ->
        fetches += position to length
        file.copyOfRange(position.toInt(), minOf(file.size, position.toInt() + length))
    }

    private fun bytes(size: Int) = ByteArray(size) { (it * 31 / 7).toByte() }

    @Test
    fun smallReadsShareTheBlockTheyAreIn() {
        val file = bytes(BLOCK + 1000)
        val card = reads(file)
        val all = ByteArray(file.size)
        for (at in file.indices step SECTOR) {
            assertEquals(minOf(SECTOR, file.size - at), card.read(at.toLong(), all, at, minOf(SECTOR, file.size - at)))
        }
        assertContentEquals(file, all)
        assertEquals(listOf(0L to BLOCK, BLOCK.toLong() to 1000), fetches)
    }

    @Test
    fun aReadAcrossBlocksAndPastTheEndGivesWhatIsThere() {
        val file = bytes(BLOCK + 10)
        val card = reads(file)
        val out = ByteArray(40)
        assertEquals(30, card.read(BLOCK - 20L, out, 5, 35))
        assertContentEquals(file.copyOfRange(BLOCK - 20, BLOCK + 10), out.copyOfRange(5, 35))
        assertEquals(-1, card.read(file.size.toLong(), out, 0, 1))
        assertEquals(0, card.read(0, out, 0, 0))
    }

    @Test
    fun aFileCutWhileItIsReadIsAnError() {
        val card = reads(bytes(100), size = 200)
        val e = assertFailsWith<IOException> { card.read(0, ByteArray(10), 0, 10) }
        assertEquals("/card changed while it was read", e.message)
    }

    @Test
    fun blocksOfALargeFileAreLetGo() {
        val card = reads(bytes(BLOCK * 14))
        val out = ByteArray(1)
        repeat(14) { card.read(it.toLong() * BLOCK, out, 0, 1) }
        card.read(13L * BLOCK, out, 0, 1)
        assertEquals(14, fetches.size)
        card.read(0, out, 0, 1)
        assertEquals(15, fetches.size)
    }

    private companion object {
        const val BLOCK = FrameCodec.MAX_PAYLOAD
        const val SECTOR = 512
    }
}
