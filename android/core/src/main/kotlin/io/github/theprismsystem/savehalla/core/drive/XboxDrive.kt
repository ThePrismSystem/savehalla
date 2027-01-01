package io.github.theprismsystem.savehalla.core.drive

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Tells which games have saves on the image of an Xbox's drive, from the names of their folders. It only reads. Sigil
 * reads and writes the saves themselves, but has no list of them. The form of the drive is from sigil's
 * docs/platforms/xbox.md: partition E: is FATX at a fixed place, and a folder is a chain of clusters with entries.
 */
class XboxDrive(
    private val disk: DiskImage,
) {
    private val head = bytes(E_AT, HEAD)
    private val cluster = head.getInt(SECTORS_AT).toLong() * SECTOR
    private val clusters: Long
    private val wide: Boolean
    private val data: Long

    init {
        if (head.getInt(0) != MAGIC || cluster !in SECTOR..LARGEST_CLUSTER) throw IOException("No Xbox drive")
        clusters = E_SIZE / cluster + 1
        wide = clusters >= WIDE_FROM
        val table = clusters * if (wide) Int.SIZE_BYTES else Short.SIZE_BYTES
        data = E_AT + PAGE + (table + PAGE - 1) / PAGE * PAGE
    }

    /** The IDs of the games with a folder for saves or data, as eight hex digits. */
    fun gameIds(): List<String> =
        folders(head.getInt(ROOT_AT))
            .filterKeys { name -> SAVES.any { it.equals(name, ignoreCase = true) } }
            .values
            .flatMap { folders(it).keys }
            .filter(ID::matches)
            .map { it.uppercase() }
            .distinct()
            .sorted()

    /** The folders in the folder that starts at cluster [first], each with its own first cluster. */
    private fun folders(first: Int): Map<String, Int> {
        val found = mutableMapOf<String, Int>()
        for (at in chain(first)) {
            val entries = bytes(data + (at - 1) * cluster, cluster.toInt())
            for (entry in 0 until cluster.toInt() step ENTRY) {
                val length = entries.get(entry).toInt() and BYTE
                if (length == 0 || length == BYTE) return found
                val isFolder = entries.get(entry + 1).toInt() and FOLDER != 0
                if (length != DELETED && length <= LONGEST_NAME && isFolder) {
                    val name = ByteArray(length) { entries.get(entry + NAME + it) }.toString(Charsets.ISO_8859_1)
                    found[name] = entries.getInt(entry + FIRST)
                }
            }
        }
        return found
    }

    /** The clusters from [first] to the end of its chain. One that goes round, or out of the partition, throws. */
    private fun chain(first: Int): Sequence<Long> =
        sequence {
            var at = first.toLong() and UNSIGNED
            var count = 0
            while (at != END) {
                if (at !in 1 until clusters || count++ > LONGEST_CHAIN) throw IOException("The Xbox drive is damaged")
                yield(at)
                at = next(at)
            }
        }

    private fun next(at: Long): Long {
        val size = if (wide) Int.SIZE_BYTES else Short.SIZE_BYTES
        val entry = bytes(E_AT + PAGE + at * size, size)
        if (wide) return entry.getInt(0).toLong() and UNSIGNED
        val value = entry.getShort(0).toLong() and NARROW_END
        return if (value == NARROW_END) END else value
    }

    private fun bytes(
        at: Long,
        length: Int,
    ): ByteBuffer = ByteBuffer.wrap(disk.read(at, length)).order(ByteOrder.LITTLE_ENDIAN)

    private companion object {
        const val E_AT = 0xABE80000L
        const val E_SIZE = 0x1312D6000L
        const val PAGE = 4096L
        const val SECTOR = 512L
        const val LARGEST_CLUSTER = 1L shl 20

        /** "FATX", then the volume's ID, how many sectors a cluster has, and where the root folder starts. */
        const val MAGIC = 0x58544146
        const val SECTORS_AT = 8
        const val ROOT_AT = 12
        const val HEAD = 16

        /** From this many clusters on, the table has 32 bits for each. */
        const val WIDE_FROM = 0xFFF0L
        const val UNSIGNED = 0xFFFFFFFFL
        const val END = 0xFFFFFFFFL
        const val NARROW_END = 0xFFFFL
        const val LONGEST_CHAIN = 4096

        /** An entry: the name's length, the attributes, the name, and the first cluster. */
        const val ENTRY = 64
        const val NAME = 2
        const val LONGEST_NAME = 42
        const val FIRST = 44
        const val BYTE = 0xFF
        const val DELETED = 0xE5
        const val FOLDER = 0x10

        val SAVES = listOf("UDATA", "TDATA")
        val ID = Regex("[0-9A-Fa-f]{8}")
    }
}
