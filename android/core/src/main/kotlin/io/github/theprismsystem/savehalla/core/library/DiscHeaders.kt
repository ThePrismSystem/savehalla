package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.io.RandomAccessFile

/**
 * [inner], with what it gets wrong about GameCube and Wii discs put right. It takes the format's name at the
 * start of a `.ciso` file for the game's ID, and any disc that starts with four letters for a GameCube game.
 * The maker of a disc is read here too.
 */
class DiscHeaders(
    private val inner: GameIdentifier,
) : GameIdentifier {
    override val version: String get() = "${inner.version}+discs2"

    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? {
        val ciso =
            platform?.takeIf { it == GAMECUBE || it == WII }?.let { system ->
                RandomAccessFile(File(path), "r").use { Ciso.open(it)?.identify(system) }
            }
        return if (ciso != null) {
            ciso.identity
        } else {
            inner
                .identify(path, platform)
                ?.takeIf { it.platform != GAMECUBE || !isOtherDisc(path, it) }
                ?.let { if (it.platform == GAMECUBE || it.platform == WII) it.copy(maker = makerIn(path, it)) else it }
        }
    }

    /** The maker on the disc at [path], when its header is where the formats that sigil reads have it. */
    private fun makerIn(
        path: String,
        identity: GameIdentity,
    ): String? =
        RandomAccessFile(File(path), "r").use { file ->
            val head = file.readOrNull(0, FORMAT)
            val at =
                when (head?.let { String(it, 0, Int.SIZE_BYTES, Charsets.ISO_8859_1) }) {
                    "WBFS" -> 1L shl head[WBFS_SECTOR_AT].toInt().coerceIn(0, MAX_SHIFT)
                    "RVZ\u0001", "WIA\u0001" -> RVZ_DISC
                    else -> 0L
                }
            file.readOrNull(at, HEADER)?.takeIf { idIn(it) == identity.rawSerial }?.let(::makerOf)
        }

    /** Whether [identity] is just the first letters of the file at [path], and that is no GameCube disc. */
    private fun isOtherDisc(
        path: String,
        identity: GameIdentity,
    ): Boolean =
        RandomAccessFile(File(path), "r").use { file ->
            val header = file.readOrNull(0, HEADER)
            header != null && idIn(header) == identity.rawSerial && header.int(GAMECUBE_MAGIC_AT) != GAMECUBE_MAGIC
        }

    /** What a `.ciso` file says it is. Null when that isn't a disc of the system asked about. */
    private class Found(
        val identity: GameIdentity?,
    )

    /**
     * A disc image in blocks of [blockSize], without those that are empty. The header has a byte for each block
     * that says whether it's there (Dolphin's CISOBlob.h).
     */
    private class Ciso(
        private val file: RandomAccessFile,
        private val blockSize: Long,
        private val map: ByteArray,
    ) {
        fun identify(platform: String): Found {
            val header = read(0, HEADER)
            val id = header?.let(::idIn)
            val isDisc =
                if (platform == WII) {
                    header?.int(WII_MAGIC_AT) == WII_MAGIC
                } else {
                    header?.int(GAMECUBE_MAGIC_AT) == GAMECUBE_MAGIC
                }
            if (id == null || !isDisc) return Found(null)
            val hex = id.toByteArray().joinToString("") { "%02X".format(it) }
            return Found(
                GameIdentity(
                    platform,
                    hex,
                    if (platform ==
                        WII
                    ) {
                        wiiFolder()
                    } else {
                        id
                    },
                    id,
                    0,
                    maker = makerOf(header),
                ),
            )
        }

        /** The save folder Dolphin names after the ticket of the game's partition. Empty when it can't be read. */
        private fun wiiFolder(): String {
            val table = read(PARTITIONS, Int.SIZE_BYTES * 2)
            val count = table?.int(0)?.toInt()?.coerceIn(1, MAX_PARTITIONS) ?: 0
            val entries = table?.let { read(it.int(Int.SIZE_BYTES) shl 2, count * ENTRY) }
            val game =
                entries
                    ?.asList()
                    ?.chunked(ENTRY)
                    ?.map { it.toByteArray() }
                    ?.firstOrNull { it.int(0) != 0L && it.int(Int.SIZE_BYTES) == 0L }
            val title =
                game
                    ?.let {
                        read(
                            (it.int(0) shl 2) + TICKET_TITLE,
                            Long.SIZE_BYTES,
                        )
                    }?.takeIf { it.int(0) != 0L }
            return title?.let { "%08x/%08x".format(it.int(0), it.int(Int.SIZE_BYTES)) }.orEmpty()
        }

        /** [size] bytes of the disc at [offset], when they are all in one block that's there. */
        private fun read(
            offset: Long,
            size: Int,
        ): ByteArray? {
            val block = offset / blockSize
            val inside = offset % blockSize
            if (block >= map.size || map[block.toInt()].toInt() != 1 || inside + size > blockSize) return null
            val before = (0 until block.toInt()).count { map[it].toInt() == 1 }
            return file.readOrNull(CISO_HEADER + before * blockSize + inside, size)
        }

        companion object {
            private const val MAP_AT = 8
            private const val CISO_HEADER = 0x8000L
            private const val PARTITIONS = 0x40000L
            private const val ENTRY = 8
            private const val MAX_PARTITIONS = 64
            private const val TICKET_TITLE = 0x1DC

            /** [file] as a compact disc image, or null when it isn't one. */
            fun open(file: RandomAccessFile): Ciso? {
                val head = file.readOrNull(0, MAP_AT)
                if (head == null || String(head, 0, Int.SIZE_BYTES, Charsets.ISO_8859_1) != "CISO") return null
                val blockSize = Integer.reverseBytes(head.int(Int.SIZE_BYTES).toInt()).toLong()
                val map = file.readOrNull(MAP_AT.toLong(), (CISO_HEADER - MAP_AT).toInt())
                return Ciso(file, blockSize.coerceAtLeast(1), map ?: ByteArray(0))
            }
        }
    }

    private companion object {
        const val GAMECUBE = "gamecube"
        const val WII = "wii"
        const val HEADER = 0x20
        const val WII_MAGIC_AT = 0x18
        const val WII_MAGIC = 0x5D1C9EA3L
        const val GAMECUBE_MAGIC_AT = 0x1C
        const val GAMECUBE_MAGIC = 0xC2339F3DL
        const val ID_LENGTH = 4
        const val MAKER_LENGTH = 2

        /** Enough of a file to know its format. A WBFS file has the size of its sectors, as a power of two, here. */
        const val FORMAT = 9
        const val WBFS_SECTOR_AT = 8
        const val MAX_SHIFT = 30

        /** Where RVZ and WIA files have a copy of the disc's header (Dolphin's WIABlob.h). */
        const val RVZ_DISC = 0x58L

        fun makerOf(header: ByteArray): String = String(header, ID_LENGTH, MAKER_LENGTH, Charsets.ISO_8859_1)

        /** The game's ID at the start of a disc, or null when that can't be one. */
        fun idIn(header: ByteArray): String? =
            String(header, 0, ID_LENGTH, Charsets.ISO_8859_1).takeIf { id ->
                id.all { it in 'A'..'Z' || it in '0'..'9' }
            }
    }
}

/** [size] bytes at [offset], or null when the file ends before. */
internal fun RandomAccessFile.readOrNull(
    offset: Long,
    size: Int,
): ByteArray? =
    // A damaged file can name any place, and seek fails for those that no file can have.
    if (offset !in 0..length() - size) {
        null
    } else {
        seek(offset)
        ByteArray(size).also(::readFully)
    }

private fun ByteArray.int(at: Int): Long =
    (0 until Int.SIZE_BYTES).fold(0L) { value, i -> (value shl Byte.SIZE_BITS) or (this[at + i].toLong() and BYTE) }

private const val BYTE = 0xFFL
