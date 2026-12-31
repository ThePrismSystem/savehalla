package io.github.theprismsystem.savehalla.core.helper

import java.io.IOException

/**
 * Reads the file at [path], [size] bytes long, in blocks and serves smaller reads from the blocks it has. Sigil
 * reads a memory card in pieces of 512 bytes, and each [fetch] is a round trip to the helper. A fetch gives
 * fewer bytes than asked for only at the end of the file.
 */
class BlockReads(
    private val path: String,
    private val size: Long,
    private val fetch: (position: Long, length: Int) -> ByteArray,
) {
    private val blocks =
        object : LinkedHashMap<Long, ByteArray>(KEPT, LOAD, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Long, ByteArray>): Boolean = size > KEPT
        }

    /** Fills as much of the range as the file holds, and returns how much that is, or -1 past its end. */
    fun read(
        position: Long,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (position >= size) return -1
        val wanted = minOf(length.toLong(), size - position).toInt()
        var filled = 0
        while (filled < wanted) {
            val at = position + filled
            val block = blocks.getOrPut(at / BLOCK) { load(at / BLOCK) }
            val from = (at % BLOCK).toInt()
            val count = minOf(wanted - filled, block.size - from)
            block.copyInto(buffer, offset + filled, from, from + count)
            filled += count
        }
        return filled
    }

    /** Ending short of the size it had when opened, the file was cut or rewritten meanwhile. */
    private fun load(index: Long): ByteArray {
        val start = index * BLOCK
        val length = minOf(BLOCK.toLong(), size - start).toInt()
        return fetch(start, length).also { if (it.size < length) throw IOException("$path changed while it was read") }
    }

    private companion object {
        const val BLOCK = FrameCodec.MAX_PAYLOAD
        const val KEPT = 12
        const val LOAD = 0.75f
    }
}
