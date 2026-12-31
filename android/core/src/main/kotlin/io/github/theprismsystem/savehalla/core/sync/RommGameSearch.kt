package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.match.TitleKey
import io.github.theprismsystem.savehalla.core.match.hasSizeOf
import io.github.theprismsystem.savehalla.core.match.isArchive
import io.github.theprismsystem.savehalla.core.match.titleKeys
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

/**
 * Looks for the files of the games RomM has saves of, by what takes least reading first. The order
 * is the player's answer, the title, the size, the game ID, then the hash.
 */
internal class RommGameSearch(
    private val shelf: GameShelf,
    private val catalog: RommCatalog,
    private val answers: MatchAnswers,
    private val step: (SyncStep) -> Unit = {},
) {
    private val matcher = Matcher { it }

    /**
     * The local files of the games [here] and of RomM's saved games on [platforms], apart from [here] itself.
     * Without [all], when their saves can't come down by themselves, no other files are opened for the saved
     * games than those of their title. Files with the same title as a game that was found count too, so the
     * surest one can be chosen.
     */
    fun gamesFor(
        here: List<LocalGame>,
        platforms: List<String>,
        all: Boolean = true,
    ): List<LocalGame> {
        val matched = here.flatMap(::romsOf).distinct()
        val known = matched.map { it.id }.toSet()
        val others =
            platforms
                .flatMap(catalog::onPlatform)
                .distinct()
                .filter { it.id in catalog.saved && it.id !in known && shelf.canPlay(it) }
        val files =
            others.flatMapIndexed { index, rom ->
                step(SyncStep.InRomm(index, others.size))
                filesOf(rom, all)
            }
        return (matched.flatMap(::titled) + files).distinctBy { it.path }
    }

    /** The files opened before this search, by the RomM games they are. */
    private val opened: Map<Int, List<LocalGame>> by lazy {
        shelf.all
            .filterNot(shelf::isUnread)
            .flatMap { game -> romsOf(game).map { it.id to game } }
            .groupBy({ it.first }, { it.second })
    }

    /** Whether RomM has [game], or may have it. */
    fun has(game: LocalGame): Boolean = listOfNotNull(shelf.open(game)).any { romsOf(it).isNotEmpty() }

    private fun filesOf(
        rom: CatalogRom,
        all: Boolean,
    ): List<LocalGame> {
        val answered = shelf.all.filter { answers.byPath[it.path] == rom.id }.mapNotNull(shelf::open)
        return answered.ifEmpty { titled(rom) }.ifEmpty {
            if (all) {
                listOfNotNull(bySize(rom) ?: byId(rom) ?: byHash(rom) ?: shelf.standIn { rom in romsOf(it) })
            } else {
                opened[rom.id].orEmpty()
            }
        }
    }

    private fun titled(rom: CatalogRom): List<LocalGame> =
        shelf.titled(rom.titleKeys).filter { isOnPlatformOf(it, rom) }.mapNotNull { openedAs(it, rom) }

    private fun bySize(rom: CatalogRom): LocalGame? =
        shelf.onPlatformOf(rom).filter(rom::hasSizeOf).firstNotNullOfOrNull { game ->
            shelf.identify(game)?.takeIf { mayBe(it, rom) }?.let { openedAs(it, rom) }
        }

    /** Every disc of a system can have one size, so an ID that says otherwise saves reading the whole file. */
    private fun mayBe(
        game: LocalGame,
        rom: CatalogRom,
    ): Boolean {
        val id = game.identity?.titleId.orEmpty()
        return id.isEmpty() || TitleIds.of(rom).let { it == null || it.equals(id, ignoreCase = true) }
    }

    private fun byId(rom: CatalogRom): LocalGame? {
        val id = TitleIds.of(rom) ?: return null
        return shelf.onPlatformOf(rom).sortedBy(shelf::isUnread).firstNotNullOfOrNull { game ->
            shelf
                .identify(
                    game,
                )?.takeIf { it.identity?.titleId.equals(id, ignoreCase = true) }
                ?.let { openedAs(it, rom) }
        }
    }

    /** Only for a game without an ID that RomM keeps in an archive, whose size says nothing of the file inside. */
    private fun byHash(rom: CatalogRom): LocalGame? =
        if (TitleIds.of(rom) == null && rom.isArchive && rom.hashes.isNotEmpty()) {
            shelf.onPlatformOf(rom).firstNotNullOfOrNull { openedAs(it, rom) }
        } else {
            null
        }

    /** [game], opened, when it matches [rom]. */
    private fun openedAs(
        game: LocalGame,
        rom: CatalogRom,
    ): LocalGame? = shelf.open(game)?.takeIf { rom in romsOf(it) }

    fun romsOf(game: LocalGame): List<CatalogRom> =
        when (val match = matcher.match(game, catalog, answers)) {
            is MatchResult.Matched -> listOf(match.rom)
            is MatchResult.Several -> match.candidates
            MatchResult.NotInRomm -> emptyList()
        }
}

/**
 * Takes the update or DLC that is [theirs] for its game, when no file is known to be the game: the one that did
 * before, or else the largest. A file of the same title without an ID may be the game, so then none is taken.
 */
private fun GameShelf.standIn(theirs: (LocalGame) -> Boolean): LocalGame? {
    val unnamed = all.filter { it.identity == null }.map { it.releaseTitle }.toSet()
    return withoutGame
        .filter { theirs(it) && it.releaseTitle !in unnamed }
        .maxWithOrNull(compareBy({ it.standsIn }, { it.size }))
        ?.let { keep(it, it.copy(standsIn = true)) }
}

private val LocalGame.releaseTitle get() = TitleKey.ofRelease(path.substringAfterLast('/'))

private fun GameShelf.onPlatformOf(rom: CatalogRom): List<LocalGame> = all.filter { isOnPlatformOf(it, rom) }

private fun isOnPlatformOf(
    game: LocalGame,
    rom: CatalogRom,
): Boolean = game.platform == null || PlatformSlugs.same(game.platform, rom.platformSlug)
