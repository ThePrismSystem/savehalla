package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SaveClaim
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.asciiOfHex
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.GameReader
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.match.hasSizeOf
import io.github.theprismsystem.savehalla.core.match.titleKeys
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.title

/**
 * Finds the games a sync is about, starting from the saves. So a file is opened only when a save on
 * the device or in RomM may be its. The library notes them in [LocalGame.savedIn].
 */
internal class SavedGames(
    private val stores: SyncStores,
    reader: GameReader,
    private val definition: EmulatorDefinition,
    private val pkg: String,
    private val catalog: RommCatalog,
) {
    private val shelf = GameShelf(stores.library, reader, definition)
    private val inRomm = RommGameSearch(shelf, catalog, stores.answers.read())

    /** Notes the games with saves in [area], the only one, or one of several that [find] has looked through. */
    fun note(
        area: SaveArea,
        only: Boolean,
    ) = if (only) find(listOf(area)) else findNewIn(area)

    /** Notes the games with saves in [areas], those at the paths [waiting], and those of the saves RomM has. */
    fun find(
        areas: List<SaveArea>,
        waiting: Set<String> = emptySet(),
    ) {
        val others = shelf.all.filter { it.path in waiting }
        val here = (areas.flatMap(::gamesIn) + others).distinctBy { it.path }.mapNotNull(shelf::open)
        val both = here + inRomm.gamesFor(here, definition.platforms)
        // A game synced before counts even while its save is away.
        val synced = stores.records.read().games
        shelf.all.filter { GameKey(pkg, it.path) in synced }.forEach(shelf::open)
        shelf.save(pkg, both.map { it.path }.toSet())
        noteWithoutFile(areas.filterIsInstance<SaveArea.ById>())
    }

    /** Notes the games in RomM that only a save here tells of, so the player can see what isn't backed up. */
    private fun noteWithoutFile(areas: List<SaveArea.ById>) {
        val missing =
            areas
                .flatMap { area ->
                    val claims = area.claims()
                    ownerless(claims, claims - shelf.all.flatMap { area.claimsOf(it, claims) }.toSet())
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

    /** The titles of the RomM games named by [left], unless another save of theirs in [claims] has an owner. */
    private fun ownerless(
        claims: Set<SaveClaim>,
        left: Set<SaveClaim>,
    ): List<String> =
        definition.platforms
            .flatMap(catalog::onPlatform)
            .distinct()
            .filter { rom ->
                left.any { rom.isNamedBy(it) } && (claims - left).none { rom.isNamedBy(it) }
            }.map { it.title }

    /** Notes the games with a save that turned up in [area] since [find]. */
    private fun findNewIn(area: SaveArea) {
        val noted =
            shelf.all
                .filter { pkg in it.savedIn }
                .map { it.path }
                .toSet()
        val fresh = gamesIn(area).filter { it.path !in noted }.mapNotNull(shelf::open)
        shelf.save(pkg, noted + fresh.map { it.path })
    }

    private fun gamesIn(area: SaveArea): List<LocalGame> =
        when (area) {
            is SaveArea.ById -> gamesIn(area)
            is SaveArea.ByName ->
                shelf.all
                    .filter(area::mayHold)
                    .mapNotNull(shelf::identify)
                    .filter(area::holds)
        }

    /**
     * Reads IDs only while a save is left that no game in RomM read so far owns. A hack can have the ID of
     * the game it changes, and RomM may have just one of them.
     */
    private fun gamesIn(area: SaveArea.ById): List<LocalGame> {
        val claims = area.claims()
        val (unread, read) = shelf.all.partition { it.identity == null && shelf.isUnread(it) }
        val owned = read.associateWith { area.claimsOf(it, claims) }.filterValues { it.isNotEmpty() }
        val left =
            (
                claims -
                    owned
                        .filterKeys(inRomm::has)
                        .values
                        .flatten()
                        .toSet()
            ).toMutableSet()
        val nobodys = (claims - owned.values.flatten().toSet()).toMutableSet()
        val found = owned.keys.toMutableList()
        val queue = likeliestFirst(unread, left).iterator()
        while (left.isNotEmpty() && queue.hasNext()) {
            val game = shelf.identify(queue.next())
            val theirs = game?.let { area.claimsOf(it, left) }.orEmpty()
            if (game != null && theirs.isNotEmpty()) {
                found += game
                nobodys -= theirs.toSet()
                if (inRomm.has(game)) left -= theirs.toSet()
            }
        }
        nobodys -=
            nameByTitle(nobodys, area)
                .also { found += it.keys }
                .values
                .flatten()
                .toSet()
        // A save nobody owns may be of a game whose ID can't be read, which the player is told of.
        val nameless = if (nobodys.isEmpty()) emptyList() else shelf.all.filter { it.identity == null }
        return found + nameless
    }

    /**
     * The games whose file doesn't give its ID, with the saves [left] that name it instead: RomM has one game
     * with the ID on the save, and only one file has that game's title.
     */
    private fun nameByTitle(
        left: Set<SaveClaim>,
        area: SaveArea.ById,
    ): Map<LocalGame, List<SaveClaim>> =
        definition.platforms
            .filter { PlatformSlugs.same(it, SWITCH) }
            .take(1)
            .flatMap(catalog::onPlatform)
            .mapNotNull { rom ->
                val id = TitleIds.of(rom)?.takeIf { catalog.byTitleId(SWITCH, it).size == 1 }
                val file = shelf.titled(rom.titleKeys).singleOrNull()?.takeIf { it.identity == null }
                if (id == null || file == null || left.none { rom.isNamedBy(it) }) {
                    null
                } else {
                    shelf.name(file, GameIdentity(SWITCH, id.uppercase(), id.uppercase(), id.uppercase(), 0))
                }
            }.associateWith { area.claimsOf(it, left) }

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

    private fun CatalogRom.isNamedBy(claim: SaveClaim): Boolean {
        val id = TitleIds.of(this).orEmpty()
        val name = claim.owner ?: claim.path
        return id.isNotEmpty() && listOfNotNull(id, asciiOfHex(id)).any { name.contains(it, ignoreCase = true) }
    }

    private companion object {
        /** Its saves are named after nothing but the game's ID, which is all sigil needs to know. */
        const val SWITCH = "switch"
    }
}
