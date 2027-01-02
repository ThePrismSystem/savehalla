package io.github.theprismsystem.savehalla.core.library

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.match.TitleIds
import kotlinx.serialization.Serializable

/** A game file in one of the player's game folders, with what was read from it. */
@Serializable
data class LocalGame(
    val path: String,
    val size: Long,
    val mtimeMs: Long,
    /** The sigil platform, or null when an extension several platforms share matched none. */
    val platform: String?,
    val identity: GameIdentity?,
    /** Null for a file over the hash limit until a match needs them. */
    val hashes: FileHashes?,
    /** A folder that is one game, such as an installed Vita app. It's never hashed. */
    val isFolder: Boolean = false,
    /** The emulator package whose own folder holds this game. Such games are read through the helper. */
    val installedBy: String? = null,
    /** What read [platform] and [identity], as [LibraryScanner.version] has it. Null for a file not opened yet. */
    val identifiedBy: String? = null,
    /** The size of the game in an archive. */
    val contentSize: Long? = null,
    /** The name of the game in an archive. Empty when none could be read, and null in an index of an older version. */
    val inside: String? = null,
    /** The emulator packages that have a save of it, or play a game RomM has a save of that this file is. */
    val savedIn: Set<String> = emptySet(),
    /** Those of [savedIn] that have no save of it on this device. RomM has one. */
    val onlyInRomm: Set<String> = emptySet(),
    /** An update or DLC file taken for its game, as no other file is known to have that game's ID. */
    val standsIn: Boolean = false,
    /** It gave no ID with the emulator's key either, so the key is no reason to open it again. */
    val triedKey: Boolean = false,
    /** What Gopher64 names its saves from. Null until a sync of it needs that. */
    val n64: N64Rom? = null,
) {
    /** Its ID, or an update's or DLC's game's. Empty when the file gives none. */
    val titleId: String get() = identity?.titleId.orEmpty()

    /**
     * A playlist or sheet that only names the files of a disc. Many games have the very same one, so what is in it
     * can hint at a game, but not tell which one it is.
     */
    val isSheet: Boolean get() = path.substringAfterLast('.').lowercase() in SHEETS

    /** A Switch or PS3 update or DLC that is no game of its own. */
    val isAddOn: Boolean get() = identity?.isAddOn == true && !standsIn
}

private val SHEETS = setOf("cue", "gdi", "m3u")

/** An older version took the start of another disc for a GameCube game's ID, and its system for that one. */
internal val LocalGame.hasNoRealId: Boolean get() = identity?.titleId?.let(TitleIds::isNone) == true

@Serializable
data class LibraryIndex(
    val games: List<LocalGame>,
    /** Game folders, and folders and files in them, the last scan couldn't read. Their games are kept from before. */
    val unavailable: Set<String> = emptySet(),
    /** What listed the games, as [LibraryScanner.version] has it. */
    val listedBy: String? = null,
    /** The folders these are the games of. Null when an older version listed them. */
    val folders: Set<String>? = null,
) {
    /** The games with a save on the device or in RomM, those synced before included. */
    fun withSaves(records: SyncRecords): List<LocalGame> {
        val synced =
            records.games.keys
                .map { it.path }
                .toSet()
        return games.filter { (it.savedIn.isNotEmpty() || it.path in synced) && !it.isAddOn }
    }

    /** This index, with the files that gave no ID counted as unopened, as one may give an ID now. */
    fun retryingNameless(): LibraryIndex =
        copy(games = games.map { if (it.identity == null) it.copy(identifiedBy = null, triedKey = false) else it })

    /**
     * This index with [scanned], what is in [more] folders, in place of what it had there. The games in the [apart]
     * folders stay, as a scan of the folder above doesn't reach them.
     */
    fun withFolders(
        scanned: LibraryIndex,
        more: Set<String>,
        apart: Set<String> = emptySet(),
    ): LibraryIndex {
        val isIn = { game: LocalGame, folders: Set<String> -> folders.any { game.path.startsWith("$it/") } }
        val paths = scanned.games.map { it.path }.toSet()
        val others = games.filter { it.path !in paths && (!isIn(it, more) || isIn(it, apart)) }
        return copy(
            games = (scanned.games + others).sortedBy { it.path },
            unavailable = unavailable + scanned.unavailable,
            folders = folders.orEmpty() + more,
        )
    }

    /** This index with [games] in place of the ones it has at their paths. */
    fun with(games: Collection<LocalGame>): LibraryIndex {
        val paths = games.map { it.path }.toSet()
        return copy(games = (this.games.filter { it.path !in paths } + games).sortedBy { it.path })
    }

    /**
     * This scan with what syncs learned while it ran: the games installed in emulators, and what was read
     * of files that haven't changed.
     */
    fun keepingChangesIn(now: LibraryIndex): LibraryIndex {
        val latest = now.games.associateBy { it.path }
        val scanned =
            games.filter { it.installedBy == null }.map { game ->
                val later = latest[game.path]?.takeIf { it.size == game.size && it.mtimeMs == game.mtimeMs }
                when {
                    later == null -> game
                    later.identity != null && !later.hasNoRealId -> later
                    else ->
                        game.copy(
                            hashes = game.hashes ?: later.hashes,
                            savedIn = later.savedIn,
                            onlyInRomm = later.onlyInRomm,
                        )
                }
            }
        val installed = now.games.filter { it.installedBy != null }
        return copy(games = (scanned + installed).sortedBy { it.path })
    }
}
