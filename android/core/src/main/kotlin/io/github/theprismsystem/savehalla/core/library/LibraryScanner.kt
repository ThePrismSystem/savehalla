package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import java.io.File

/**
 * Finds the games in the player's game folders. A file counts when an emulator definition opens
 * its extension; a playlist (.m3u) or cue sheet (.cue) stands for the files it names. Files that
 * haven't changed since [scan]'s `previous` index keep what was read from them.
 */
class LibraryScanner(
    definitions: List<EmulatorDefinition>,
    private val identifier: GameIdentifier,
    private val hashLimit: Long = DEFAULT_HASH_LIMIT,
) {
    /** Lower-case extension to the platforms that open it, in the order the definitions list them. */
    private val platforms: Map<String, List<String>> =
        definitions
            .flatMap { definition ->
                definition.extensions.flatMap { (platform, extensions) ->
                    extensions.map { it.lowercase() to platform }
                }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.distinct() }

    fun scan(
        folders: List<File>,
        previous: LibraryIndex,
    ): LibraryIndex {
        val known = previous.games.associateBy { it.path }
        val files = folders.flatMap { walk(it) }.distinct()
        val named = files.flatMap { referencedBy(it) }.toSet()
        val games =
            files
                .filter { it.canonicalPath !in named }
                .map { file -> reuse(known[file.path], file) ?: read(file) }
                .sortedBy { it.path }
        return LibraryIndex(games)
    }

    /** The game with its hashes, reading them now if the scan skipped them. */
    fun ensureHashes(game: LocalGame): LocalGame =
        if (game.hashes !=
            null
        ) {
            game
        } else {
            game.copy(hashes = FileHasher.hash(File(game.path)))
        }

    private fun walk(folder: File): List<File> =
        folder
            .walkTopDown()
            .onEnter { it == folder || !it.name.startsWith(".") }
            .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in platforms }
            .toList()

    private fun reuse(
        previous: LocalGame?,
        file: File,
    ): LocalGame? = previous?.takeIf { it.size == file.length() && it.mtimeMs == file.lastModified() }

    private fun read(file: File): LocalGame {
        val candidates = platforms.getValue(file.extension.lowercase())
        val found =
            candidates.firstNotNullOfOrNull { platform ->
                identifier.identify(file.path, platform)?.let {
                    platform to
                        it
                }
            }
        val platform = found?.first ?: candidates.singleOrNull()
        val hashes = if (file.length() <= hashLimit) FileHasher.hash(file) else null
        return LocalGame(file.path, file.length(), file.lastModified(), platform, found?.second, hashes)
    }

    /** The files a playlist or cue sheet names, and the tracks of the cue sheets a playlist names. */
    private fun referencedBy(file: File): List<String> =
        when (file.extension.lowercase()) {
            "m3u" -> {
                val entries = file.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                val listed = entries.map { File(file.parentFile, it) }
                listed.map { it.canonicalPath } +
                    listed.filter { it.extension.lowercase() == "cue" && it.isFile }.flatMap { tracks(it) }
            }
            "cue" -> tracks(file)
            else -> emptyList()
        }

    private fun tracks(cue: File): List<String> =
        cue
            .readLines()
            .mapNotNull { CUE_FILE.find(it)?.groupValues?.get(1) }
            .map { File(cue.parentFile, it).canonicalPath }

    companion object {
        /** Larger files are hashed only when a match needs them. */
        const val DEFAULT_HASH_LIMIT = 256L shl 20
        private val CUE_FILE = Regex("""^\s*FILE\s+"([^"]+)"""", RegexOption.IGNORE_CASE)
    }
}
