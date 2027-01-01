package io.github.theprismsystem.savehalla.helper

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Makes a qcow2 image as `qemu-img create` does (qemu's docs/interop/qcow2.txt): a header, the counts of how often
 * each cluster is used, a table of tables, then the tables and the clusters that have something in them.
 */
internal object Qcow2Drive {
    private const val SIZE = 65536
    private const val PER_TABLE = SIZE / 8L
    private const val USED = 1L shl 63
    private const val COUNTS = 2
    private const val FIRST_TABLE = 3

    /** Writes an image of a drive of [length] bytes with [parts] on it. With [cutEnd], it ends after the last of them. */
    fun write(
        file: File,
        length: Long,
        parts: Map<Long, ByteArray>,
        cutEnd: Boolean = false,
    ) {
        val clusters = sortedMapOf<Long, ByteArray>()
        var end = 0
        for ((at, bytes) in parts.toSortedMap()) {
            bytes.forEachIndexed { i, byte ->
                clusters.getOrPut((at + i) / SIZE) { ByteArray(SIZE) }[((at + i) % SIZE).toInt()] = byte
            }
            end = ((at + bytes.size - 1) % SIZE).toInt() + 1
        }
        val tables = clusters.keys.groupBy { it / PER_TABLE }
        val first = ByteBuffer.allocate(SIZE)
        val image = mutableListOf(header(length), table(0 to COUNTS.toLong() * SIZE), ByteArray(SIZE), first.array())
        for ((index, inTable) in tables) {
            val table = ByteBuffer.allocate(SIZE)
            first.putLong((index * 8).toInt(), image.size.toLong() * SIZE or USED)
            image += table.array()
            for (cluster in inTable) {
                table.putLong((cluster % PER_TABLE * 8).toInt(), image.size.toLong() * SIZE or USED)
                image += clusters.getValue(cluster)
            }
        }
        ByteBuffer.wrap(image[COUNTS]).run { repeat(image.size) { putShort(1) } }
        RandomAccessFile(file, "rw").use { out ->
            image.forEach(out::write)
            if (cutEnd) out.setLength((image.size - 1L) * SIZE + end)
        }
    }

    private fun table(entry: Pair<Int, Long>) = ByteBuffer.allocate(SIZE).putLong(entry.first, entry.second).array()

    private fun header(length: Long): ByteArray {
        val head = ByteBuffer.allocate(SIZE)
        head
            .putInt(0, 0x514649FB)
            .putInt(4, 3)
            .putInt(20, 16)
            .putLong(24, length)
        head.putInt(36, ((length / SIZE + PER_TABLE) / PER_TABLE).toInt()).putLong(40, FIRST_TABLE.toLong() * SIZE)
        head.putLong(48, SIZE.toLong()).putInt(56, 1)
        // A count has 16 bits, and the header 104 bytes.
        return head.putInt(96, 4).putInt(100, 104).array()
    }
}
