package io.github.theprismsystem.savehalla.core.library

import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import java.security.MessageDigest

/**
 * What Gopher64 names an N64 game's saves from: the [name] in its header, and the SHA-256 of the game in the order
 * the console reads it. Sigil knows the same saves by a shorter [hash], so a file has a name for each.
 */
@Serializable
data class N64Rom(
    val name: String,
    val sha256: String,
) {
    /** What Gopher64 calls the game's saves and states, without the ending. */
    val saveName: String get() = "$name-${sha256.uppercase()}"

    /**
     * What sigil is told is the hash of the game, as long as the one it expects. It only looks for file names with the
     * start of it, and those are made here.
     */
    val hash: String get() = sha256.take(HASH)

    /** What sigil calls the same saves. */
    private val sigilName: String get() = "$name-${hash.take(HASH_IN_NAME)}"

    /** The game's name as sigil takes it from mupen64plus for a game that one doesn't know. */
    val goodName: String get() = "$name (unknown rom)"

    /** The name on the device of the file that sigil calls [path]. */
    fun onDevice(path: String): String = path.renamed(sigilName, saveName)

    /** What sigil calls the file at [path] on the device. */
    fun forSigil(path: String): String = path.renamed(saveName, sigilName)

    private fun String.renamed(
        from: String,
        to: String,
    ): String {
        val folder = substringBeforeLast('/', "")
        val file = substringAfterLast('/')
        if (!file.startsWith("$from.")) return this
        return listOf(folder, to + file.removePrefix(from)).filter { it.isNotEmpty() }.joinToString("/")
    }

    companion object {
        private const val HASH = 32
        private const val HASH_IN_NAME = 8
        private const val CHUNK = 1 shl 20
        private const val WORD = 4
        private val HEADER_NAME = 0x20 until 0x34
        private val GAME_ID = 0x3B until 0x3E
        private val NOT_IN_NAMES = Regex("[^a-zA-Z0-9_ -]")
        private val SWAPPED = setOf("sra", "fla")

        /** How many bytes are turned around together, by the first word of the file. */
        private val ORDERS = mapOf("80371240" to 1, "37804012" to 2, "40123780" to WORD)

        /** The game in [file], or null when it isn't an N64 game. */
        fun read(file: File): N64Rom? = file.inputStream().use(::read)

        private fun read(input: InputStream): N64Rom? {
            val sha256 = MessageDigest.getInstance("SHA-256")
            var chunk = input.upTo(CHUNK)
            val order = ORDERS[FileHasher.hex(chunk.copyOf(WORD))]
            val name = order?.let { nameIn(turned(chunk, it)) }
            if (order == null || name == null) return null
            while (chunk.isNotEmpty()) {
                LongReads.awaitTurn()
                sha256.update(turned(chunk, order))
                chunk = input.upTo(CHUNK)
            }
            return N64Rom(name, FileHasher.hex(sha256.digest()))
        }

        /** The name in the header, or the game's ID when it has none. */
        private fun nameIn(rom: ByteArray): String? {
            if (rom.size <= GAME_ID.last) return null
            val name = text(rom, HEADER_NAME)?.replace(NOT_IN_NAMES, "")?.trim().orEmpty()
            return name.ifEmpty { text(rom, GAME_ID)?.let { if ('\u0000' in it) "UNK" else it } }
        }

        private fun text(
            rom: ByteArray,
            at: IntRange,
        ): String? =
            try {
                rom.decodeToString(at.first, at.last + 1, throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                null
            }

        /**
         * [bytes] of the save at [path], with those of SRAM and flash turned around in each word. Gopher64 keeps them
         * as the console reads them, and the emulators that sigil knows keep them the other way.
         */
        fun turnedForSigil(
            path: String,
            bytes: ByteArray,
        ): ByteArray = if (path.substringAfterLast('.') in SWAPPED) turned(bytes, WORD) else bytes

        private fun turned(
            bytes: ByteArray,
            by: Int,
        ): ByteArray {
            if (by == 1) return bytes
            val whole = bytes.size - bytes.size % by
            return ByteArray(bytes.size) { i -> if (i < whole) bytes[i - i % by + by - 1 - i % by] else bytes[i] }
        }
    }
}
