package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * [inner], which also tells the PS3 packages (.pkg) that are an update or DLC. These have the ID of their game, but
 * are no game of their own. The header of a package says what it holds (RPCS3's Crypto/unpkg.h).
 */
class Ps3Packages(
    private val inner: GameIdentifier,
) : GameIdentifier {
    override val version: String get() = "${inner.version}+pkg1"

    override fun identify(
        path: String,
        platform: String?,
    ): GameIdentity? {
        val known = inner.identify(path, platform)
        if (known == null || !PlatformSlugs.same(known.platform, PS3)) return known
        return if (RandomAccessFile(File(path), "r").use(::isAddOn)) known.copy(addOn = true) else known
    }

    private fun isAddOn(file: RandomAccessFile): Boolean {
        val header = file.readOrNull(0, HEADER)?.let(ByteBuffer::wrap)?.takeIf { it.getInt(0) == MAGIC } ?: return false
        val notes = notesAt(file, header.getInt(NOTES_AT).toLong(), header.getInt(COUNT_AT).coerceAtMost(MAX_NOTES))
        return notes[CONTENT_TYPE] == GAME_DATA || (notes[FLAGS] ?: 0) and PATCH != 0
    }

    /** The [count] notes about the package at [start]: the first four bytes of each, by its number. */
    private fun notesAt(
        file: RandomAccessFile,
        start: Long,
        count: Int,
    ): Map<Int, Int> {
        val notes = HashMap<Int, Int>()
        var at = start
        repeat(count) {
            val note = file.readOrNull(at, NOTE)?.let(ByteBuffer::wrap) ?: return notes
            notes[note.getInt(0)] = note.getInt(VALUE_AT)
            at += VALUE_AT + note.getInt(SIZE_AT)
        }
        return notes
    }

    private companion object {
        const val PS3 = "ps3"
        const val HEADER = 16
        const val MAGIC = 0x7F504B47
        const val NOTES_AT = 8
        const val COUNT_AT = 12
        const val MAX_NOTES = 64

        // A note has its number, the size of its value, and the value.
        const val NOTE = 12
        const val SIZE_AT = 4
        const val VALUE_AT = 8

        const val CONTENT_TYPE = 2

        /** Updates and DLC. A game has another type. */
        const val GAME_DATA = 4
        const val FLAGS = 3
        const val PATCH = 0x10
    }
}
