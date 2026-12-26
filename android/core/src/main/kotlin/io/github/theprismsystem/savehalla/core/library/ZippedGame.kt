package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files

/** The one game file in a zip or 7z. */
class ZippedGame private constructor(
    private val archive: File,
    private val entry: String,
    val size: Long,
    private val memoryKiB: Int,
) {
    val extension: String = extensionOf(entry)

    /** [block] with the game unpacked to a file of its own, which is deleted after; an entry over [limit] throws. */
    fun <T> unpacked(
        limit: Long,
        block: (File) -> T,
    ): T {
        val copy = Files.createTempFile("zipped", ".$extension").toFile()
        try {
            val opened = GameArchive.open(archive, memoryKiB) ?: throw IOException("${archive.name} can't be read")
            opened.use { it.open(entry).use { input -> copyUpTo(limit, input, copy) } }
            return block(copy)
        } finally {
            copy.delete()
        }
    }

    /** The size an archive gives needn't be true, so the copy stops at [limit]. */
    private fun copyUpTo(
        limit: Long,
        input: InputStream,
        copy: File,
    ) = copy.outputStream().use { output ->
        val buffer = ByteArray(BUFFER)
        var left = limit
        var count = input.read(buffer)
        while (count >= 0) {
            left -= count
            if (left < 0) throw IOException("The game in ${archive.name} is larger than it says")
            output.write(buffer, 0, count)
            count = input.read(buffer)
        }
    }

    companion object {
        private const val BUFFER = 1 shl 16

        private fun extensionOf(name: String) = name.substringAfterLast('/').substringAfterLast('.', "").lowercase()

        /** The game in [file], or null when it holds none, or several, with one of [extensions], or is no archive. */
        fun find(
            file: File,
            extensions: Set<String>,
            memoryKiB: Int = GameArchive.MEMORY_KIB,
        ): ZippedGame? =
            GameArchive.open(file, memoryKiB)?.use { archive ->
                archive.files
                    .filter { extensionOf(it.name) in extensions }
                    .take(2)
                    .toList()
                    .singleOrNull()
                    ?.let { ZippedGame(file, it.name, it.size, memoryKiB) }
            }
    }
}

/** The games emulators open from a zip or 7z, by the definitions' [EmulatorDefinition.zipped]. */
internal class ZippedGames(
    definitions: List<EmulatorDefinition>,
    private val hashLimit: Long,
) {
    /** Lower-case extension of a game in an archive to the platforms that open it there. */
    val platforms: Map<String, List<String>> =
        definitions
            .flatMap { definition ->
                definition.zipped.flatMap { platform ->
                    definition.extensions[platform].orEmpty().map { it.lowercase() to platform }
                }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.distinct() }

    /** The game in [file], or null when it isn't an archive that holds one. */
    fun find(file: File): ZippedGame? = ZippedGame.find(file, platforms.keys)

    /** The hashes of [file], or of the game in it, as RomM hashes an archive. */
    fun hash(file: File): FileHashes =
        find(file)?.let { game -> game.unpacked(game.size) { FileHasher.hash(it) } } ?: FileHasher.hash(file)

    /** [game], the one in [file], read from a copy of it; one over the hash limit isn't unpacked. */
    fun read(
        file: File,
        game: ZippedGame,
        identifier: GameIdentifier,
        version: String,
    ): LocalGame {
        val candidates = platforms.getValue(game.extension)
        val unread =
            LocalGame(
                file.path,
                file.length(),
                file.lastModified(),
                candidates.singleOrNull(),
                null,
                null,
                identifiedBy = version,
            )
        if (game.size !in 0..hashLimit) return unread
        return game.unpacked(game.size) { copy ->
            val (platform, identity) = identifier.firstMatch(copy.path, candidates)
            unread.copy(platform = platform, identity = identity, hashes = FileHasher.hash(copy))
        }
    }
}
