package io.github.theprismsystem.savehalla.core.library

import java.io.File

/** Opens game files for their IDs and hashes, when a sync needs them. */
class GameReader internal constructor(
    private val platforms: Map<String, List<String>>,
    private val zips: ZippedGames,
    private val identifier: GameIdentifier,
    /** As [LibraryScanner.version]. */
    val version: String,
    private val hashLimit: Long,
    private val keys: GameKeys,
) {
    /**
     * Whether [game]'s file is still to be opened for its ID: this version hasn't yet, or it gave none and an
     * emulator's key is here since.
     */
    fun isUnread(game: LocalGame): Boolean =
        // Only the helper can open a file in an emulator's own folder.
        !game.isFolder &&
            game.installedBy == null &&
            (game.identifiedBy != version || (game.identity == null && !game.triedKey && keys.mayOpen(game.platform)))

    /** [game] with its ID read, if this version hasn't yet. As it was if the file can't be read. */
    fun identify(game: LocalGame): LocalGame =
        if (isUnread(game)) readOrNull { read(game, File(game.path)) } ?: game else game

    private fun read(
        game: LocalGame,
        file: File,
    ): LocalGame {
        val hadKey = keys.header != null
        val zipped = zips.find(file)
        if (zipped != null) return zips.read(game, zipped, identifier).copy(identifiedBy = version)
        val (platform, identity) = identifier.firstMatch(file.path, platforms[file.ending].orEmpty())
        return game.copy(
            platform = platform,
            identity = identity,
            identifiedBy = version,
            triedKey =
                hadKey && identity == null,
        )
    }

    /** [game] with its ID, and its hashes too unless it's over the limit and waits for a match to need them. */
    fun open(game: LocalGame): LocalGame {
        val read = identify(game)
        return if ((read.contentSize ?: read.size) <= hashLimit) ensureHashes(read) else read
    }

    /** The game with its hashes, reading them now if the scan skipped them. Without them if the file can't be read. */
    fun ensureHashes(game: LocalGame): LocalGame =
        if (game.hashes != null || game.isFolder) {
            game
        } else {
            readOrNull { game.copy(hashes = zips.hash(File(game.path))) } ?: game
        }

    /** The game with its [LocalGame.n64]. Without it if the file can't be read or is no N64 game. */
    fun withN64(game: LocalGame): LocalGame =
        if (game.n64 != null || game.isFolder) {
            game
        } else {
            readOrNull { game.copy(n64 = zips.opened(File(game.path), N64Rom::read)) } ?: game
        }
}
