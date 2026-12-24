package io.github.theprismsystem.savehalla.core.library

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
    /** A folder that is one game, such as an installed Vita app; it's never hashed. */
    val isFolder: Boolean = false,
    /** The emulator package whose own folder holds this game; such games are read through the helper. */
    val installedBy: String? = null,
)

@Serializable
data class LibraryIndex(
    val games: List<LocalGame>,
    /** Game folders the last scan couldn't read; their games are kept from the scan before. */
    val unavailable: Set<String> = emptySet(),
) {
    /**
     * This scan with what other syncs wrote while it ran: the games installed in emulators, and
     * hashes read since for files that haven't changed.
     */
    fun keepingChangesIn(now: LibraryIndex): LibraryIndex {
        val latest = now.games.associateBy { it.path }
        val scanned =
            games.filter { it.installedBy == null }.map { game ->
                val later = latest[game.path]
                val hashedSince =
                    game.hashes == null &&
                        later?.hashes != null &&
                        later.size == game.size &&
                        later.mtimeMs == game.mtimeMs
                if (hashedSince) later else game
            }
        return LibraryIndex((scanned + now.games.filter { it.installedBy != null }).sortedBy { it.path }, unavailable)
    }
}
