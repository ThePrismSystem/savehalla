package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.library.GameReader
import io.github.theprismsystem.savehalla.core.library.KeptHashes
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.isOtherVariantThan
import io.github.theprismsystem.savehalla.core.match.roms

/** The games in the library that sync, with the RomM game each one is. */
internal class MatchedGames(
    private val stores: SyncStores,
    reader: GameReader,
) {
    private val hashes = KeptHashes(stores.library, reader)

    /** Whether RomM's games as last read lack one that [pkg] has saves of, unless the player said RomM lacks it. */
    fun anyMissing(
        definition: EmulatorDefinition,
        pkg: String,
        catalog: RommCatalog,
    ): Boolean {
        val matcher = Matcher { it }
        val answers = stores.answers.read()
        return stores.library.read().games.any { game ->
            pkg in game.savedIn &&
                game.path !in answers.byPath &&
                definition.plays(game) &&
                matcher.match(game, catalog, answers) == MatchResult.NotInRomm
        }
    }

    /**
     * The matched games of [pkg]'s that have saves, and the paths of those that match several RomM
     * games. So are those of a hack, a beta or the like when RomM has the original and no file here is that, or the
     * other way round. With the original here too, [OneFilePerRom] settles them. With [hash], hashes matching needs are
     * read and kept. Without, as in a launch check, only the stored ones count, and so does a game that RomM or
     * another emulator has a save of. [step] is told of a file read for its hashes.
     */
    fun targets(
        definition: EmulatorDefinition,
        pkg: String,
        catalog: RommCatalog,
        hash: Boolean = true,
        step: (SyncStep) -> Unit = {},
    ): Pair<List<GameTarget>, List<String>> {
        val matcher =
            if (hash) {
                Matcher { game ->
                    step(SyncStep.Reading(game.path.substringAfterLast('/')))
                    hashes.of(game)
                }
            } else {
                Matcher { it }
            }
        val answers = stores.answers.read()
        val synced = stores.records.read().games
        val results =
            stores.library
                .read()
                .games
                .filter(definition::plays)
                .map { it to (pkg in it.savedIn || GameKey(pkg, it.path) in synced) }
                .filter { (_, known) -> known || !hash }
                .map { (game, known) -> Triple(game, known, matcher.match(game, catalog, answers)) }
                .filter { (game, known, match) ->
                    // Another emulator's save can be for this one as well.
                    known ||
                        game.savedIn.isNotEmpty() ||
                        (match as? MatchResult.Matched)?.rom?.id in catalog.saved
                }.map { (game, _, match) -> game to match }
        if (hash) stores.forgetWrongMatches(pkg, results, catalog, answers)
        val targets =
            results.mapNotNull { (game, result) ->
                (result as? MatchResult.Matched)?.let { GameTarget(game, it.rom.id, game.path, it.by) }
            }
        val unsure =
            targets
                .groupBy { it.romId }
                .values
                .filter { files -> files.none { it.isSure(catalog) } }
                .flatten()
        val several = results.filter { it.second is MatchResult.Several }.map { it.first.path }
        return targets - unsure.toSet() to several + unsure.map { it.game.path }
    }
}

private fun GameTarget.isSure(catalog: RommCatalog) = catalog.byId(romId)?.let { !isOtherVariantThan(it) } != false

/**
 * Drops what [pkg] synced of a game as one in RomM that it can't be, and what was asked about that. Up to beta.1 a disc
 * was matched by the hash of its sheet, which other games have too, and a file by its name alone when its region was a
 * short one. A game the player chose stays, and so does one that is still found or asked about.
 */
private fun SyncStores.forgetWrongMatches(
    pkg: String,
    results: List<Pair<LocalGame, MatchResult>>,
    catalog: RommCatalog,
    answers: MatchAnswers,
) = records.update { all ->
    val wrong =
        results
            .filter { (game, match) ->
                val rom = all.game(pkg, game.path)?.let { catalog.byId(it.romId) }
                rom != null && game.path !in answers.byPath && rom !in match.roms && Matcher.cannotBe(game, rom)
            }.map { (game, _) -> GameKey(pkg, game.path) }
            .toSet()
    all.copy(
        games = all.games - wrong,
        conflicts = all.conflicts.filterKeys { it.game !in wrong },
        answers = all.answers.filterKeys { it.game !in wrong },
    )
}
