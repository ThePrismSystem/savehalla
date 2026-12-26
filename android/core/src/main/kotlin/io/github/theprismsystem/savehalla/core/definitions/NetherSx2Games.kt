package io.github.theprismsystem.savehalla.core.definitions

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** NetherSX2's `gamelist.cache`, which says which game a CRC is: its settings for a game are named by CRC alone. */
internal object NetherSx2Games {
    private const val MAGIC = "GLCE"

    /** What follows an entry's texts: type, region, size and date before the CRC, and compatibility after it. */
    private const val BEFORE_CRC = 1 + 1 + Long.SIZE_BYTES + Long.SIZE_BYTES

    /** The serial for each CRC, in eight upper-case hex digits. What comes after a damaged entry is left out. */
    fun serials(cache: ByteArray): Map<String, String> {
        val games = mutableMapOf<String, String>()
        val bytes = ByteBuffer.wrap(cache).order(ByteOrder.LITTLE_ENDIAN)
        try {
            if (bytes.text(MAGIC.length) != MAGIC) return emptyMap()
            // The version.
            bytes.getInt()
            while (bytes.hasRemaining()) {
                bytes.text(bytes.getInt())
                val serial = bytes.text(bytes.getInt())
                bytes.text(bytes.getInt())
                bytes.text(BEFORE_CRC)
                games["%08X".format(bytes.getInt())] = serial
                bytes.get()
            }
        } catch (_: BufferUnderflowException) {
            // Cut short, or a version laid out another way.
        }
        return games
    }

    private fun ByteBuffer.text(length: Int): String {
        if (length !in 0..remaining()) throw BufferUnderflowException()
        return ByteArray(length).also(::get).decodeToString()
    }

    /** [files] with those named `<CRC>.ini` renamed `<serial>_<CRC>.ini`, as PCSX2 names them. */
    fun named(
        files: Map<String, String>,
        serials: Map<String, String>,
    ): Map<String, String> =
        files.mapKeys { (name, _) ->
            listOfNotNull(serials[name.removeSuffix(".ini").uppercase()], name).joinToString("_")
        }
}
