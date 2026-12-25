package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import java.io.File
import java.io.IOException

/**
 * Finds the games in the game folders. A file counts when an emulator definition opens its
 * extension; a playlist (.m3u) or cue sheet (.cue) stands for the files it names; a folder holding
 * one of a definition's `folderGames` markers is one game. Games that haven't changed since
 * [scan]'s `previous` index keep what was read from them, but one without an ID is read again each time,
 * and so is every game once [version] changes.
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

    private val zips = ZippedGames(definitions, hashLimit)

    /** Marker path to the platforms whose folder games it marks. */
    private val markers: Map<String, List<String>> =
        definitions
            .flatMap { definition ->
                definition.folderGames.flatMap { marker -> definition.platforms.map { marker to it } }
            }.groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.distinct() }

    /** What identifies the games: the identifier and the platforms it's asked about. */
    val version: String = "${identifier.version}/${Integer.toHexString(
        listOf(platforms, markers, zips.platforms).toString().hashCode(),
    )}"

    /**
     * The games in [folders]. A folder that is missing or can't be listed, such as an SD card that is
     * out, or a file that can't be read, keeps its games from [previous] and is named in
     * [LibraryIndex.unavailable]. [soFar] is given what the scan knows after every [SAVE_EVERY] games read, so
     * one that's cut short goes on from there.
     */
    fun scan(
        folders: List<File>,
        previous: LibraryIndex,
        soFar: (LibraryIndex) -> Unit = {},
    ): LibraryIndex {
        val known = previous.games.associateBy { it.path }
        val (readable, missing) = folders.partition { it.list() != null }
        val failed = missing.map { it.path }.toMutableSet()
        val found = readable.flatMap { walk(it, failed) }.distinct()
        val (gameFolders, files) = found.partition { it.isDirectory }

        fun <T> tried(
            file: File,
            read: () -> T,
        ): T? = readOrNull(read).also { if (it == null) failed += file.path }
        val fresh = mutableMapOf<String, LocalGame>()

        fun readNow(
            file: File,
            read: () -> LocalGame,
        ): LocalGame? =
            tried(file, read)?.also {
                fresh[it.path] = it
                if (fresh.size % SAVE_EVERY == 0) soFar(previous.with(fresh.values))
            }
        val named = files.flatMap { file -> tried(file) { referencedBy(file) }.orEmpty() }.toSet()
        val games =
            files
                .filter { it.canonicalPath !in named }
                .mapNotNull { file ->
                    reuse(known[file.path], file) ?: readNow(file) { read(file, known[file.path]) }
                } +
                gameFolders.mapNotNull { folder ->
                    reuse(known[folder.path], folder) ?: readNow(folder) { readFolder(folder) }
                }
        val scanned = games.map { it.path }.toSet()
        val kept =
            previous.games.filter { game ->
                val unread = failed.any { game.path == it || game.path.startsWith("$it/") }
                game.path !in scanned && (game.installedBy != null || unread)
            }
        return LibraryIndex((games + kept).sortedBy { it.path }, failed)
    }

    /** The game with its hashes, reading them now if the scan skipped them; without them if the file can't be read. */
    fun ensureHashes(game: LocalGame): LocalGame =
        if (game.hashes != null || game.isFolder) {
            game
        } else {
            readOrNull { game.copy(hashes = zips.hash(File(game.path))) } ?: game
        }

    /**
     * The game files under [folder], and the folders that are games, without what's inside those. Folders that
     * can't be listed go in [failed], but not the ones Android keeps from every app.
     */
    private fun walk(
        folder: File,
        failed: MutableSet<String>,
    ): List<File> {
        val games = mutableListOf<File>()
        folder
            .walkTopDown()
            .onEnter { dir ->
                val isGame = dir != folder && marker(dir) != null
                if (isGame) games += dir
                (dir == folder || !dir.name.startsWith(".")) && !isGame && !isPrivate(dir)
            }.onFail { dir, _ -> failed += dir.path }
            .filter { it.isFile && !it.name.startsWith(".") && isGame(it) }
            .forEach { games += it }
        return games
    }

    /** Whether an emulator opens [file]; a zip counts when it holds one game. */
    private fun isGame(file: File): Boolean =
        file.extension.lowercase() in platforms || readOrNull { zips.find(file) } != null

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
        val (platform, identity) = identifier.firstMatch(copy.path, candidates)
        return LocalGame(path, 0, mtimeMs, platform, identity, null, true, installedBy = pkg, identifiedBy = version)
    }

    private fun readFolder(folder: File): LocalGame {
        val marker = checkNotNull(marker(folder))
        val candidates = markers.getValue(marker)
        val (platform, identity) = identifier.firstMatch(File(folder, marker).path, candidates)
        return LocalGame(folder.path, 0, folder.lastModified(), platform, identity, null, true, identifiedBy = version)
    }

    private fun reuse(
        previous: LocalGame?,
        file: File,
    ): LocalGame? = previous?.takeIf { it.identity != null && it.identifiedBy == version && isUnchanged(it, file) }

    /** Reads which game [file] is; the hashes of [previous] still count when the file hasn't changed. */
    private fun read(
        file: File,
        previous: LocalGame?,
    ): LocalGame {
        zips.find(file)?.let { return zips.read(file, it, identifier, version) }
        val candidates = platforms.getValue(file.extension.lowercase())
        val (platform, identity) = identifier.firstMatch(file.path, candidates)
        val hashes =
            previous?.takeIf { isUnchanged(it, file) }?.hashes
                ?: if (file.length() <= hashLimit) FileHasher.hash(file) else null
        return LocalGame(
            file.path,
            file.length(),
            file.lastModified(),
            platform,
            identity,
            hashes,
            identifiedBy = version,
        )
    }

    companion object {
        /** Larger files are hashed only when a match needs them. */
        const val DEFAULT_HASH_LIMIT = 256L shl 20

        /** How many games are read between two saves of the index. */
        internal const val SAVE_EVERY = 20
    }
}

/** [read]'s result, or null when the file couldn't be read. */
private fun <T> readOrNull(read: () -> T): T? =
    try {
        read()
    } catch (_: IOException) {
        null
    }

private fun isUnchanged(
    game: LocalGame,
    file: File,
) = (game.isFolder || game.size == file.length()) && game.mtimeMs == file.lastModified()

/** Folders in `Android` that Android lets no other app list. */
private fun isPrivate(dir: File) = dir.parentFile?.name == "Android" && dir.name in setOf("data", "obb")

private val CUE_FILE = Regex("""^\s*FILE\s+"([^"]+)"""", RegexOption.IGNORE_CASE)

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
