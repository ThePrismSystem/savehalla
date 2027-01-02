package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.upload.DiscFiles
import java.io.File
import java.io.IOException

/**
 * Lists the games in the game folders, and reads one when a sync asks for it. These count as games:
 * - a file whose extension an emulator definition opens. A `.bin` or `.gz` file must hold a disc too
 * - a playlist (.m3u) or cue sheet (.cue), which stands for the files it names
 * - a folder holding one of a definition's `folderGames` markers
 *
 * [scan] opens only what a list can't do without: playlists and sheets, folder games, and archives,
 * whose game it names without unpacking it. Files that haven't changed since its `previous` index
 * keep what was read from them.
 */
class LibraryScanner(
    definitions: List<EmulatorDefinition>,
    private val identifier: GameIdentifier,
    private val hashLimit: Long = DEFAULT_HASH_LIMIT,
    /** Whether the app has All files access. Without it, Android lists the folders without the games. */
    private val filesAccess: () -> Boolean = { true },
    /** Told how far a scan is, and null once it ends. */
    private val onProgress: (ScanProgress?) -> Unit = {},
    /** What the emulators have to read encrypted games with. The [identifier] uses the same. */
    val keys: GameKeys = GameKeys(),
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

    /** Reads the games of this scanner's lists. */
    val reader: GameReader by lazy { GameReader(platforms, zips, identifier, version, hashLimit, keys) }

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
     * The games in [folders]. A folder that is missing or can't be listed, such as an SD card that
     * is out, keeps its games from [previous]. So does a file that can't be read, and every folder
     * without [filesAccess]. All are named in [LibraryIndex.unavailable]. [soFar] is given what the
     * scan knows after every [SAVE_EVERY]
     * games listed, so one that's cut short goes on from there. With [retry], a file that was opened and gave
     * no ID counts as unopened. It may give one now, as an encrypted game does once its keys are there.
     */
    fun scan(
        folders: List<File>,
        previous: LibraryIndex,
        retry: Boolean = true,
        soFar: (LibraryIndex) -> Unit = {},
    ): LibraryIndex =
        try {
            list(folders, if (retry) previous.retryingNameless() else previous, soFar)
        } finally {
            onProgress(null)
        }

    private fun list(
        folders: List<File>,
        previous: LibraryIndex,
        soFar: (LibraryIndex) -> Unit,
    ): LibraryIndex {
        val known = previous.games.associateBy { it.path }
        val (readable, missing) = folders.partition { filesAccess() && it.list() != null }
        val failed = missing.map { it.path }.toMutableSet()
        val gameFolders = mutableSetOf<File>()
        val seen = readable.flatMap { walk(it, failed, gameFolders) }.distinct()
        val files =
            seen.filterIndexed { index, file ->
                onProgress(ScanProgress(index, seen.size, reading = false))
                isListed(file, known[file.path])
            }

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
        val alone = files.filter { it.canonicalPath !in named }
        val total = alone.size + gameFolders.size
        var read = 0

        fun step() = onProgress(ScanProgress(read++, total, reading = true))
        val games =
            alone
                .mapNotNull { file ->
                    step()
                    listed(known[file.path], file)?.let(zips::withInside) ?: readNow(file) { list(file) }
                } +
                gameFolders.mapNotNull { folder ->
                    step()
                    reuse(known[folder.path], folder) ?: readNow(folder) { readFolder(folder) }
                }
        val scanned = games.map { it.path }.toSet()
        val kept =
            previous.games.filter { game ->
                val unread = failed.any { game.path == it || game.path.startsWith("$it/") }
                game.path !in scanned && (game.installedBy != null || unread)
            }
        return LibraryIndex((games + kept).sortedBy { it.path }, failed, version)
    }

    /**
     * The files under [folder], without what's inside the folders that are games, which go in [games]. Folders
     * that can't be listed go in [failed], but not the ones Android keeps from every app.
     */
    private fun walk(
        folder: File,
        failed: MutableSet<String>,
        games: MutableSet<File>,
    ): List<File> =
        folder
            .walkTopDown()
            .onEnter { dir ->
                val isGame = dir != folder && marker(dir) != null
                if (isGame) games += dir
                (dir == folder || !(dir.name.startsWith(".") || dir.name in NO_GAMES)) && !isGame && !isPrivate(dir)
            }.onFail { dir, _ -> failed += dir.path }
            .filter { it.isFile && !it.name.startsWith(".") }
            .toList()

    /** Whether [file] is a game, going by what is [known] of it or else by what's in it. */
    private fun isListed(
        file: File,
        known: LocalGame?,
    ): Boolean {
        val listed = listed(known, file)
        // One an emulator opens. A zip or 7z counts when it holds one game.
        val isGame = { file.ending in platforms || readOrNull { zips.find(file) } != null }
        return (listed != null || isGame()) &&
            // A file that can't be read now may still be a disc.
            (listed?.identity != null || !DiscImages.isUnsure(file) || readOrNull { DiscImages.holds(file) } != false)
    }

    private fun marker(dir: File): String? = markers.keys.firstOrNull { File(dir, it).isFile }

    /**
     * A game installed in an emulator's own folder at [path]. It is identified from [copy], a copy
     * of its [marker] the helper made, as the app can't read the emulator's folder itself.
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

    /**
     * What [previous] has of [file], when it hasn't changed. One whose ID was none, from an older version,
     * starts over, as its system was wrong too.
     */
    private fun listed(
        previous: LocalGame?,
        file: File,
    ): LocalGame? =
        previous
            ?.takeIf {
                !it.hasNoRealId &&
                    isUnchanged(it, file) &&
                    (it.platform != null || file.ending in platforms)
            }

    /** [file] as a list has it: of the only system its extension can mean, or of none yet. */
    private fun list(file: File): LocalGame {
        val zipped = zips.find(file)
        val candidates =
            if (zipped == null) {
                platforms.getValue(file.ending)
            } else {
                zips.platforms.getValue(zipped.extension)
            }
        val game =
            LocalGame(
                file.path,
                file.length(),
                file.lastModified(),
                candidates.singleOrNull(),
                null,
                null,
                contentSize = zipped?.size,
                inside = zipped?.entry,
            )
        // An archive's name doesn't say which systems its game can be of.
        return if (zipped != null && candidates.size > 1) reader.identify(game) else game
    }

    companion object {
        /** Larger files are hashed only when a match needs them. */
        const val DEFAULT_HASH_LIMIT = 256L shl 20

        /** How many files are listed between two saves of the index. */
        internal const val SAVE_EVERY = 500
    }
}

/** [read]'s result, or null when the file couldn't be read. */
internal fun <T> readOrNull(read: () -> T): T? =
    try {
        read()
    } catch (_: IOException) {
        null
    }

private fun isUnchanged(
    game: LocalGame,
    file: File,
) = (game.isFolder || game.size == file.length()) && game.mtimeMs == file.lastModified()

/** Folders that hold thousands of files and no game: a launcher's artwork and the PS3's firmware. */
private val NO_GAMES = setOf("downloaded_media", "dev_flash")

/** Folders in `Android` that Android lets no other app list. */
private fun isPrivate(dir: File) = dir.parentFile?.name == "Android" && dir.name in setOf("data", "obb")

/** The files a playlist, cue sheet or gdi names, and the tracks of the sheets a playlist names. */
internal fun referencedBy(file: File): List<String> =
    if (file.extension.equals("m3u", ignoreCase = true)) {
        val entries = file.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val listed = entries.map { File(file.parentFile, it) }
        (listed + listed.filter { it.isFile }.flatMap(DiscFiles::tracks)).map { it.canonicalPath }
    } else {
        DiscFiles.tracks(file).map { it.canonicalPath }
    }
