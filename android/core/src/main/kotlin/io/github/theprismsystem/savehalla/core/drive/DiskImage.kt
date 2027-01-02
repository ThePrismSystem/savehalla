package io.github.theprismsystem.savehalla.core.drive

import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** What a drive image holds can't be read, now or later. A file that can't be reached throws another error. */
class DamagedDrive(
    why: String,
) : IOException(why)

/** A file read at any place: [read] gives up to the asked number of bytes, fewer only at the end. */
fun interface ReadAt : AutoCloseable {
    fun read(
        at: Long,
        length: Int,
    ): ByteArray

    override fun close() = Unit
}

/** What a console's drive holds, from a file that is the drive byte for byte or a qcow2 image of it. */
fun interface DiskImage {
    /** All [length] bytes from [at]. Throws when the drive ends before. */
    fun read(
        at: Long,
        length: Int,
    ): ByteArray

    companion object {
        fun of(file: ReadAt): DiskImage =
            if (ByteBuffer.wrap(file.whole(0, Int.SIZE_BYTES)).getInt() == Qcow2.MAGIC) {
                Qcow2(file)
            } else {
                DiskImage(file::whole)
            }
    }
}

private fun ReadAt.whole(
    at: Long,
    length: Int,
): ByteArray = read(at, length).also { if (it.size < length) throw damaged() }

private fun damaged() = DamagedDrive("The drive image ends too early or is damaged")

/** A qcow2 image, as qemu's docs/interop/qcow2.txt describes it. One with a feature not read here throws. */
private class Qcow2(
    private val file: ReadAt,
) : DiskImage {
    private val head = ByteBuffer.wrap(file.whole(0, HEAD))
    private val bits = head.getInt(CLUSTER_BITS_AT)
    private val tables = head.getInt(TABLES_AT)
    private val features = if (head.getInt(VERSION_AT) >= WITH_FEATURES) head.getLong(FEATURES_AT) else 0L

    init {
        val isPlain = head.getLong(BACKING_AT) == 0L && head.getInt(CRYPT_AT) == 0 && features == 0L
        if (!isPlain || bits !in SMALLEST_BITS..LARGEST_BITS) throw DamagedDrive("A drive image of an unknown form")
    }

    private val cluster = 1 shl bits

    override fun read(
        at: Long,
        length: Int,
    ): ByteArray {
        val out = ByteArray(length)
        var done = 0
        while (done < length) {
            val start = ((at + done) and (cluster - 1L)).toInt()
            val count = minOf(length - done, cluster - start)
            part(at + done, start, count)?.copyInto(out, done)
            done += count
        }
        return out
    }

    /** [count] bytes of the cluster that has [at], from its [start]. Null for one that was never written. */
    private fun part(
        at: Long,
        start: Int,
        count: Int,
    ): ByteArray? {
        val perTable = cluster / Long.SIZE_BYTES
        val index = at shr bits
        if (index / perTable >= tables) throw damaged()
        val table = long(head.getLong(FIRST_TABLE_AT) + index / perTable * Long.SIZE_BYTES) and PLACE
        val entry = if (table == 0L) 0L else long(table + index % perTable * Long.SIZE_BYTES)
        return when {
            entry and COMPRESSED != 0L -> unpacked(entry).copyOfRange(start, start + count)
            entry and ZEROS != 0L || entry and PLACE == 0L -> null
            else -> file.whole((entry and PLACE) + start, count)
        }
    }

    private fun long(at: Long) = ByteBuffer.wrap(file.whole(at, Long.SIZE_BYTES)).getLong()

    private fun unpacked(entry: Long): ByteArray {
        val shift = COMPRESSED_BITS - (bits - Byte.SIZE_BITS)
        val at = entry and (1L shl shift) - 1
        val sectors = ((entry and COMPRESSED - 1) shr shift) + 1
        val packed = file.read(at, (sectors * SECTOR - at % SECTOR).toInt())
        val inflater = Inflater(true)
        return try {
            inflater.setInput(packed)
            ByteArray(cluster).also { if (inflater.inflate(it) != cluster) throw damaged() }
        } catch (e: DataFormatException) {
            throw damaged().apply { initCause(e) }
        } finally {
            inflater.end()
        }
    }

    companion object {
        /** "QFI" and 0xFB. */
        const val MAGIC = 0x514649FB
        private const val HEAD = 80
        private const val VERSION_AT = 4
        private const val BACKING_AT = 8
        private const val CLUSTER_BITS_AT = 20
        private const val CRYPT_AT = 32
        private const val TABLES_AT = 36
        private const val FIRST_TABLE_AT = 40
        private const val FEATURES_AT = 72
        private const val WITH_FEATURES = 3
        private const val SMALLEST_BITS = 9
        private const val LARGEST_BITS = 21
        private const val SECTOR = 512

        /** What is in an entry of a table: where the cluster is, and how it is kept. */
        private const val PLACE = 0x00FFFFFFFFFFFE00L
        private const val COMPRESSED = 1L shl 62
        private const val COMPRESSED_BITS = 62
        private const val ZEROS = 1L
    }
}
