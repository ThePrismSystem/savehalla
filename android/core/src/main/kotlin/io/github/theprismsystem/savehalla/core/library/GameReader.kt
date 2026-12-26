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
) {
    /** [game] with its ID read, if this version hasn't yet; as it was if the file can't be read. */
    fun identify(game: LocalGame): LocalGame =
        if (game.identifiedBy == version || game.isFolder) {
            game
        } else {
            readOrNull { read(game, File(game.path)) } ?: game
        }

    private fun read(
        game: LocalGame,
        file: File,
    ): LocalGame {
        val zipped = zips.find(file)
        if (zipped != null) return zips.read(game, zipped, identifier).copy(identifiedBy = version)
        val (platform, identity) = identifier.firstMatch(file.path, platforms[file.extension.lowercase()].orEmpty())
        return game.copy(platform = platform, identity = identity, identifiedBy = version)
    }

    /** [game] with its ID, and its hashes too unless it's over the limit and waits for a match to need them. */
    fun open(game: LocalGame): LocalGame {
        val read = identify(game)
        return if ((read.contentSize ?: read.size) <= hashLimit) ensureHashes(read) else read
    }

    /** The game with its hashes, reading them now if the scan skipped them; without them if the file can't be read. */
    fun ensureHashes(game: LocalGame): LocalGame =
        if (game.hashes != null || game.isFolder) {
            game
        } else {
            readOrNull { game.copy(hashes = zips.hash(File(game.path))) } ?: game
        }
}
