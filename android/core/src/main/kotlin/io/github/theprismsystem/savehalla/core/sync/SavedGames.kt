package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SaveClaim
import io.github.theprismsystem.savehalla.core.backup.SaveLocator
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.asciiOfHex
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.library.GameReader
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.match.hasSizeOf
import io.github.theprismsystem.savehalla.core.match.titleKeys
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.title

/** What a search goes by: RomM's games as in [catalog], and whether their saves can come down, as [pulls] says. */
internal class GameSearch(
    val catalog: RommCatalog,
    val pulls: Boolean,
    val step: (SyncStep) -> Unit = {},
)

/**
 * Finds the games a sync is about, starting from the saves. So a file is opened only when a save on
 * the device or in RomM may be its. The library notes them in [LocalGame.savedIn].
 */
internal class SavedGames(
    private val stores: SyncStores,
    reader: GameReader,
    private val definition: EmulatorDefinition,
    private val pkg: String,
    private val search: GameSearch,
) {
    private val catalog = search.catalog
    private val shelf = GameShelf(stores.library, reader, definition)
    private val unnamed = UnnamedGames(shelf, catalog, definition)
    private val inRomm = RommGameSearch(shelf, catalog, stores.answers.read(), search.step)

    /** Notes the games with saves in [area], the only one, or one of several that [find] has looked through. */
    fun note(
        area: SaveArea,
        only: Boolean,
    ) = if (only) find(listOf(area)) else findNewIn(area)

    /**
     * Notes the games with saves in [areas], those at the paths [waiting], and when they can come down, those of
     * the saves RomM has.
     */
    fun find(
        areas: List<SaveArea>,
        waiting: Set<String> = emptySet(),
    ) {
        val others = shelf.all.filter { it.path in waiting }
        val here = (areas.flatMap(::gamesIn) + others).distinctBy { it.path }.mapNotNull(shelf::open)
        // Without its ID, a save that only RomM has can't come down.
        val both =
            here +
                inRomm.gamesFor(here, definition.platforms, search.pulls).map {
                    unnamed.identified(it, inRomm.romsOf(it))
                }
        // A game synced before counts even while its save is away.
        val synced = stores.records.read().games
        shelf.all.filter { GameKey(pkg, it.path) in synced }.forEach(shelf::open)
        val paths = both.map { it.path }.toSet()
        shelf.save(pkg, paths, away = paths - here.map { it.path }.toSet())
        noteWithoutFile(areas.filterIsInstance<SaveArea.ById>())
    }

    /**
     * Notes the games in RomM that only a save here tells of, so the player can see what isn't backed up. Not those
     * whose save synced before the file went away, nor those that a file without a readable ID may be.
     */
    private fun noteWithoutFile(areas: List<SaveArea.ById>) {
        val synced =
            stores.records
                .read()
                .games
                .filter { (key, record) -> key.pkg == pkg && record.hasSynced }
                .values
                .map { it.romId }
                .toSet()
        val missing =
            areas
                .flatMap { area ->
                    val claims = area.claims()
                    val left = claims - shelf.all.flatMap { area.claimsOf(it, claims) }.toSet()
                    val unsynced =
                        catalog.ownerless(definition.platforms, claims, left).filter { it.id !in synced }
                    val told =
                        if (unsynced.isEmpty()) emptyList() else namelessIn(area).flatMap(inRomm::romsOf).map { it.id }
                    unsynced.filter { it.id !in told }.map { it.title }
                }.distinct()
                .sorted()
        if (stores.records
                .read()
                .withoutFile[pkg]
                .orEmpty() == missing
        ) {
            return
        }
        stores.records.update { all ->
            val others = all.withoutFile - pkg
            all.copy(withoutFile = if (missing.isEmpty()) others else others + (pkg to missing))
        }
    }

    /** Notes the games with a save that turned up in [area] since [find]. */
    private fun findNewIn(area: SaveArea) {
        // When [area] is the part of an app for one console, the shelf lacks the games of the others. A game that
        // turned out to be of another system isn't on it either, but the library still has that one as it was.
        val mine = shelf.all.map { it.path }.toSet()
        val all =
            shelf.all +
                stores.library
                    .read()
                    .games
                    .filter { it.path !in mine && !definition.plays(it) }
        val noted =
            all
                .filter { pkg in it.savedIn }
                .map { it.path }
                .toSet()
        val fresh = gamesIn(area).filter { it.path !in noted || pkg in it.onlyInRomm }.mapNotNull(shelf::open)
        val away =
            all
                .filter { pkg in it.onlyInRomm }
                .map { it.path }
                .toSet()
        val now = fresh.map { it.path }.toSet()
        shelf.save(pkg, noted + now, away - now)
    }

    private fun gamesIn(area: SaveArea): List<LocalGame> =
        when (area) {
            is SaveArea.ById -> gamesIn(area)
            is SaveArea.ByName -> {
                val named = shelf.all.filter(area::mayHold)
                named
                    .mapIndexedNotNull { index, game -> identify(game, index, named.size) }
                    .filter(area::holds)
            }
        }

    /** Reads the ID of [game], the [index]th of [total]. */
    private fun identify(
        game: LocalGame,
        index: Int,
        total: Int,
    ): LocalGame? {
        if (shelf.isUnread(game)) search.step(SyncStep.Finding(index, total))
        return shelf.identify(game)
    }

    /**
     * Reads IDs only while a save is left that no game in RomM read so far owns. A hack can have the ID of
     * the game it changes, and RomM may have just one of them.
     */
    private fun gamesIn(area: SaveArea.ById): List<LocalGame> {
        val claims = area.claims()
        // Any game of the system can have a save on a card for all, so its first owner isn't its only one.
        val forAll = claims.filter { SaveLocator.isSharedVolume(it.path) }.toSet()
        val (unread, read) = shelf.all.filter(area::mayHold).partition { it.identity == null && shelf.isUnread(it) }
        val owned = read.associateWith { area.claimsOf(it, claims) }.filterValues { it.isNotEmpty() }
        val left =
            (
                claims -
                    owned
                        .filterKeys(inRomm::has)
                        .values
                        .flatten()
                        .toSet() + forAll
            ).toMutableSet()
        val nobodys = (claims - owned.values.flatten().toSet()).toMutableSet()
        val found = owned.keys.toMutableList()
        val queue = likeliestFirst(unread, left).withIndex().iterator()
        while (left.isNotEmpty() && queue.hasNext()) {
            val (index, next) = queue.next()
            val game = identify(next, index, unread.size)
            val theirs = game?.let { area.claimsOf(it, left) }.orEmpty()
            if (game != null && theirs.isNotEmpty()) {
                found += game
                nobodys -= theirs.toSet()
                if (inRomm.has(game)) left -= theirs.toSet() - forAll
            }
        }
        nobodys -=
            unnamed
                .name(nobodys, area)
                .also { found += it.keys }
                .values
                .flatten()
                .toSet()
        val standIns = standInsFor(nobodys, area)
        found += standIns.keys
        nobodys -= standIns.values.flatten().toSet()
        // A save nobody owns may be of a game whose ID can't be read, which the player is told of.
        return found + if (nobodys.isEmpty()) emptyList() else namelessIn(area)
    }

    /**
     * The games in [area] whose ID can't be read. Not one whose ID is known another way: that ID is on no save
     * here.
     */
    private fun namelessIn(area: SaveArea.ById): List<LocalGame> =
        shelf.all.filter {
            area.mayHold(it) && it.identity == null && unnamed.idOf(it, inRomm.romsOf(it)) == null
        }

    /** An update or DLC for each game that has one of the saves [left] but no file known to be it. */
    private fun standInsFor(
        left: Set<SaveClaim>,
        area: SaveArea.ById,
    ): Map<LocalGame, List<SaveClaim>> =
        shelf.withoutGame
            .filter { area.claimsOf(it, left).isNotEmpty() }
            .groupBy { it.titleId }
            .values
            // The one that did before, as it has the record. Else one RomM has, then the largest, which may hold the
            // game too.
            .map { all -> all.maxWith(compareBy({ it.standsIn }, { inRomm.romsOf(it).isNotEmpty() }, { it.size })) }
            .mapNotNull { shelf.keep(it, it.copy(standsIn = true)) }
            .associateWith { area.claimsOf(it, left) }

    /** [games] with those first that look like the RomM games whose IDs are on the saves [left]. */
    private fun likeliestFirst(
        games: List<LocalGame>,
        left: Set<SaveClaim>,
    ): List<LocalGame> {
        if (left.isEmpty() || games.isEmpty()) return games
        val named = definition.platforms.flatMap(catalog::onPlatform).filter { rom -> left.any { rom.isNamedBy(it) } }
        val titled = shelf.titled(named.flatMap { it.titleKeys }).map { it.path }.toSet()
        return games.sortedBy { game ->
            when {
                game.path in titled -> 0
                named.any { it.hasSizeOf(game) } -> 1
                else -> 2
            }
        }
    }
}

/** The games on [platforms] named by [left], unless another save of theirs in [claims] has an owner. */
private fun RommCatalog.ownerless(
    platforms: List<String>,
    claims: Set<SaveClaim>,
    left: Set<SaveClaim>,
): List<CatalogRom> =
    platforms.flatMap(::onPlatform).distinct().filter { rom ->
        left.any { rom.isNamedBy(it) } && (claims - left).none { rom.isNamedBy(it) }
    }

private fun CatalogRom.isNamedBy(claim: SaveClaim): Boolean {
    val id = TitleIds.of(this).orEmpty()
    return id.isNotEmpty() && listOfNotNull(id, asciiOfHex(id)).any { claim.names(it) }
}
