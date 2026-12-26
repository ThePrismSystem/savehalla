package io.github.theprismsystem.savehalla.sigil

import java.nio.ByteBuffer

/**
 * A GameCube memory card as Dolphin keeps it in a .raw file. It has a header, two copies of the
 * directory and of the block map, then the files' blocks. Each file is a GCI: its 64-byte directory
 * entry and its blocks.
 */
object SyntheticGcCard {
    private const val BLOCK = 0x2000
    private const val ENTRY = 64
    private const val SYSTEM_BLOCKS = 5
    private const val MBITS = 4

    /** A one-block GCI for [gameCode] (4 letters) and [maker] (2), its data filled with [fill]. */
    fun gci(
        gameCode: String,
        maker: String,
        name: String,
        fill: Byte,
    ): ByteArray {
        val entry = ByteBuffer.allocate(ENTRY)
        entry
            .put(gameCode.toByteArray())
            .put(maker.toByteArray())
            .put(0xFF.toByte())
            .put(0)
        entry.put(name.toByteArray().copyOf(32))
        entry
            .putInt(0)
            .putInt(-1)
            .putShort(0)
            .putShort(0)
            .put(4)
            .put(0)
            .putShort(0)
            .putShort(1)
            .putShort(-1)
            .putInt(0)
        return entry.array() + ByteArray(BLOCK) { fill }
    }

    /** A 4 Mbit card (59 blocks for files) holding [gcis], in order. */
    fun card(gcis: List<ByteArray>): ByteArray {
        val blocks = MBITS * 16
        val card = ByteArray(blocks * BLOCK) { 0xFF.toByte() }
        val buffer = ByteBuffer.wrap(card)
        // Header
        for (i in 0 until 0x26) card[i] = 0
        buffer.putShort(0x22, MBITS.toShort())
        buffer.putShort(0x1FA, 0)
        checksum(card, 0, 0x1FC, 0x1FC)
        // Directory and block map, two copies each
        val directory = ByteArray(BLOCK) { 0xFF.toByte() }
        val map = ByteArray(BLOCK)
        var next = SYSTEM_BLOCKS
        gcis.forEachIndexed { index, gci ->
            val count = (gci.size - ENTRY) / BLOCK
            val entry = gci.copyOfRange(0, ENTRY)
            ByteBuffer.wrap(entry).putShort(0x36, next.toShort()).putShort(0x38, count.toShort())
            entry.copyInto(directory, index * ENTRY)
            gci.copyInto(card, next * BLOCK, ENTRY, gci.size)
            for (b in 0 until count) {
                val block = next + b
                val link = if (b == count - 1) 0xFFFF else block + 1
                ByteBuffer.wrap(map).putShort(0x0A + (block - SYSTEM_BLOCKS) * 2, link.toShort())
            }
            next += count
        }
        ByteBuffer.wrap(directory).putShort(0x1FFA, 0)
        checksum(directory, 0, 0x1FFC, 0x1FFC)
        ByteBuffer
            .wrap(
                map,
            ).putShort(0x04, 0)
            .putShort(0x06, (blocks - next).toShort())
            .putShort(0x08, (next - 1).toShort())
        checksum(map, 4, BLOCK, 0)
        for (copy in 0 until 2) {
            directory.copyInto(card, (1 + copy) * BLOCK)
            map.copyInto(card, (3 + copy) * BLOCK)
        }
        return card
    }

    /** The game codes of the files on [card], from the directory with the higher update counter. */
    fun gameCodes(card: ByteArray): List<String> {
        val buffer = ByteBuffer.wrap(card)
        val first = buffer.getShort(BLOCK + 0x1FFA).toInt() and 0xFFFF
        val second = buffer.getShort(2 * BLOCK + 0x1FFA).toInt() and 0xFFFF
        val directory = if (second > first) 2 * BLOCK else BLOCK
        return (0 until 127)
            .map { card.copyOfRange(directory + it * ENTRY, directory + it * ENTRY + 4) }
            .filter { code -> code.any { it != 0xFF.toByte() } }
            .map { String(it) }
    }

    private fun checksum(
        data: ByteArray,
        from: Int,
        until: Int,
        at: Int,
    ) {
        var sum = 0
        var inverse = 0
        val buffer = ByteBuffer.wrap(data)
        for (i in from until until step 2) {
            val word = buffer.getShort(i).toInt() and 0xFFFF
            sum = (sum + word) and 0xFFFF
            inverse = (inverse + (word xor 0xFFFF)) and 0xFFFF
        }
        if (sum == 0xFFFF) sum = 0
        if (inverse == 0xFFFF) inverse = 0
        buffer.putShort(at, sum.toShort()).putShort(at + 2, inverse.toShort())
    }
}
