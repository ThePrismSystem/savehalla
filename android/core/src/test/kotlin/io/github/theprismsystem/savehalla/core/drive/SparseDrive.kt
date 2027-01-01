package io.github.theprismsystem.savehalla.core.drive

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** An Xbox's drive of which only the written pages take memory, with E: formatted as the console does. */
internal class SparseDrive : ReadAt {
    private val pages = mutableMapOf<Long, ByteArray>()
    var size = DRIVE

    init {
        write(E, "FATX".toByteArray())
        write(E + 8, little(CLUSTER / 512).plus(little(1)))
        link(1, END)
        empty(1)
    }

    fun write(
        at: Long,
        bytes: ByteArray,
    ) = bytes.forEachIndexed { i, byte ->
        pages.getOrPut((at + i) / PAGE) { ByteArray(PAGE) }[((at + i) % PAGE).toInt()] = byte
    }

    override fun read(
        at: Long,
        length: Int,
    ): ByteArray =
        ByteArray(minOf(length.toLong(), maxOf(size - at, 0)).toInt()) { i ->
            pages[(at + i) / PAGE]?.get(((at + i) % PAGE).toInt()) ?: 0
        }

    /** Says in the table that [next] comes after [cluster]. */
    fun link(
        cluster: Int,
        next: Int,
    ) = write(E + PAGE + cluster * 4L, little(next))

    fun empty(cluster: Int) = write(placeOf(cluster), ByteArray(CLUSTER) { -1 })

    /** Puts a folder, or what [attributes] say, at [index] in the folder at [cluster]. [GONE] is a removed one. */
    fun entry(
        cluster: Int,
        index: Int,
        name: String,
        first: Int,
        attributes: Int = 0x10,
    ) {
        val entry = ByteArray(64)
        entry[0] = (if (name == GONE) 0xE5 else name.length).toByte()
        entry[1] = attributes.toByte()
        name.toByteArray().copyInto(entry, 2)
        little(first).copyInto(entry, 44)
        write(placeOf(cluster) + index * 64L, entry)
    }

    private fun placeOf(cluster: Int) = DATA + (cluster - 1L) * CLUSTER

    private fun little(value: Int) =
        ByteBuffer
            .allocate(4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(value)
            .array()

    companion object {
        const val DRIVE = 0x1DD156000L
        const val E = 0xABE80000L
        const val PAGE = 4096
        const val CLUSTER = 16384
        const val END = -1
        const val GONE = "gone"
        private const val CLUSTERS = 0x1312D6000L / CLUSTER + 1
        private const val DATA = E + PAGE + (CLUSTERS * 4 + PAGE - 1) / PAGE * PAGE

        /** With saves of three games, one of them in capitals and one only with data, over two clusters. */
        fun withGames() =
            SparseDrive().apply {
                entry(1, 0, "UDATA", 2)
                entry(1, 1, "TDATA", 4)
                entry(1, 2, "CACHE", 6)
                listOf(2, 3, 4, 6).forEach(::empty)
                link(2, 3)
                listOf(3, 4, 6).forEach { link(it, END) }
                repeat(CLUSTER / 64) { entry(2, it, GONE, 9) }
                entry(2, 5, "4d530064", 9)
                entry(3, 0, "4D530004", 9)
                entry(3, 1, "readme", 9)
                entry(3, 2, "11111111", 9, attributes = 0)
                entry(4, 0, "4d530064", 9)
                entry(4, 1, "54540001", 9)
                entry(6, 0, "22222222", 9)
            }
    }
}
