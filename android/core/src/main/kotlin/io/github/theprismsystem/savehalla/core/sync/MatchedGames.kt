package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.library.GameReader
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog

/** The games in the library that sync, with the RomM game each one is. */
internal class MatchedGames(
    private val stores: SyncStores,
    private val reader: GameReader,
) {
    /**
     * The matched games of [pkg]'s that have saves, and the paths of those that match several RomM
     * games. With [hash], hashes matching needs are read and kept. Without, only the stored ones
     * count.
     */
    fun targets(
        definition: EmulatorDefinition,
        pkg: String,
        catalog: RommCatalog,
        hash: Boolean = true,
    ): Pair<List<GameTarget>, List<String>> {
        val matcher = if (hash) Matcher(::hashed) else Matcher { it }
        val answers = stores.answers.read()
        val synced = stores.records.read().games
        val results =
            stores.library
                .read()
                .games
                .filter { definition.plays(it) && (pkg in it.savedIn || GameKey(pkg, it.path) in synced) }
                .map { it to matcher.match(it, catalog, answers) }
        val targets =
            results.mapNotNull { (game, result) ->
                (result as? MatchResult.Matched)?.let { GameTarget(game, it.rom.id, game.path, it.by) }
            }
        return targets to results.filter { it.second is MatchResult.Several }.map { it.first.path }
    }

    /** [game] with its hashes, kept as soon as they're read: a large file takes long. */
    private fun hashed(game: LocalGame): LocalGame =
        reader.ensureHashes(game).also { read ->
            if (read != game) {
                stores.library.update { index ->
                    index.copy(
                        games =
                            index.games.map {
                                if (it.path ==
                                    read.path
                                ) {
                                    it.copy(hashes = read.hashes)
                                } else {
                                    it
                                }
                            },
                    )
                }
            }
        }
}
