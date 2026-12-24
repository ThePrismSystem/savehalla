package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import java.io.File
import java.io.IOException

/**
 * Finds the games in the game folders. A file counts when an emulator definition opens its
 * extension; a playlist (.m3u) or cue sheet (.cue) stands for the files it names; a folder holding
 * one of a definition's `folderGames` markers is one game. Games that haven't changed since
 * [scan]'s `previous` index keep what was read from them.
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

    /** Marker path to the platforms whose folder games it marks. */
    private val markers: Map<String, List<String>> =
        definitions
            .flatMap { definition ->
                definition.folderGames.flatMap { marker -> definition.platforms.map { marker to it } }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.distinct() }

    /**
     * The games in [folders]. A folder that is missing or can't be listed, such as an SD card that is
     * out, keeps its games from [previous] and is named in [LibraryIndex.unavailable]. A file that
     * can't be read is left out until a later scan can read it.
     */
    fun scan(
        folders: List<File>,
        previous: LibraryIndex,
    ): LibraryIndex {
        val known = previous.games.associateBy { it.path }
        val (readable, unavailable) = folders.partition { it.list() != null }
        val found = readable.flatMap { walk(it) }.distinct()
        val (gameFolders, files) = found.partition { it.isDirectory }
        val named = files.flatMap { readOrNull { referencedBy(it) }.orEmpty() }.toSet()
        val kept =
            previous.games.filter { game ->
                game.installedBy != null || unavailable.any { game.path.startsWith("${it.path}/") }
            }
        val games =
            files
                .filter { it.canonicalPath !in named }
                .mapNotNull { file -> reuse(known[file.path], file) ?: readOrNull { read(file) } } +
                gameFolders.mapNotNull { folder ->
                    reuse(known[folder.path], folder)
                        ?: readOrNull { readFolder(folder) }
                } +
                kept
        return LibraryIndex(games.sortedBy { it.path }, unavailable.map { it.path }.toSet())
    }

    /** The game with its hashes, reading them now if the scan skipped them; without them if the file can't be read. */
    fun ensureHashes(game: LocalGame): LocalGame =
        if (game.hashes != null || game.isFolder) {
            game
        } else {
            readOrNull { game.copy(hashes = FileHasher.hash(File(game.path))) } ?: game
        }

    /** The game files under [folder], and the folders that are games, without what's inside those. */
    private fun walk(folder: File): List<File> {
        val games = mutableListOf<File>()
        folder
            .walkTopDown()
            .onEnter { dir ->
                val isGame = dir != folder && marker(dir) != null
                if (isGame) games += dir
                (dir == folder || !dir.name.startsWith(".")) && !isGame
            }.filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in platforms }
            .forEach { games += it }
        return games
    }

    private fun marker(dir: File): String? = markers.keys.firstOrNull { File(dir, it).isFile }

    /**
     * A game installed in an emulator's own folder at [path], identified from [copy], a copy of its
     * [marker] the helper made, as the app can't read the emulator's folder itself.
     */
    fun installedGame(
        path: String,
        mtimeMs: Long,
        marker: String,
        copy: File,
        pkg: String,
    ): LocalGame {
        val candidates = markers[marker].orEmpty()
        val found =
            candidates.firstNotNullOfOrNull { platform ->
                identifier.identify(copy.path, platform)?.let {
                    platform to
                        it
                }
            }
        val platform = found?.first ?: candidates.singleOrNull()
        return LocalGame(path, 0, mtimeMs, platform, found?.second, null, isFolder = true, installedBy = pkg)
    }

    private fun readFolder(folder: File): LocalGame {
        val marker = checkNotNull(marker(folder))
        val candidates = markers.getValue(marker)
        val found =
            candidates.firstNotNullOfOrNull { platform ->
                identifier.identify(File(folder, marker).path, platform)?.let {
                    platform to
                        it
                }
            }
        val platform = found?.first ?: candidates.singleOrNull()
        return LocalGame(folder.path, 0, folder.lastModified(), platform, found?.second, null, isFolder = true)
    }

    private fun reuse(
        previous: LocalGame?,
        file: File,
    ): LocalGame? = previous?.takeIf { (it.isFolder || it.size == file.length()) && it.mtimeMs == file.lastModified() }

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

/** [read]'s result, or null when the file couldn't be read. */
private fun <T> readOrNull(read: () -> T): T? =
    try {
        read()
    } catch (_: IOException) {
        null
    }
