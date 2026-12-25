package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

sealed interface MatchResult {
    data class Matched(
        val rom: CatalogRom,
        val by: MatchedBy,
    ) : MatchResult

    /** More than one RomM game could be this file; the player picks. */
    data class Several(
        val candidates: List<CatalogRom>,
    ) : MatchResult

    data object NotInRomm : MatchResult
}

/**
 * This result as the question a sync asks about a file: which of several RomM games it is, or, with one
 * candidate, whether it's this file rather than another whose saves count as that game's.
 */
fun MatchResult.question(): MatchResult.Several? =
    when (this) {
        is MatchResult.Several -> this
        is MatchResult.Matched -> MatchResult.Several(listOf(rom))
        MatchResult.NotInRomm -> null
    }

/** How a file was matched, surest first. */
enum class MatchedBy { ANSWER, HASH, ID, TITLE }

/**
 * Finds a local game in RomM: the player's answer first, then the file's hash, then its game ID on
 * the same platform, then its name. A file too large to hash during the scan is hashed only when the
 * ID gives no single answer.
 */
class Matcher(
    private val ensureHashes: (LocalGame) -> LocalGame,
) {
    fun match(
        game: LocalGame,
        catalog: RommCatalog,
        answers: MatchAnswers,
    ): MatchResult =
        answered(game, catalog, answers) ?: game.hashes?.let { byHash(catalog.byHash(it, game.platform)) }
            ?: byIdOrLateHash(game, catalog).let { if (it == MatchResult.NotInRomm) byTitle(game, catalog) else it }

    /** An answer naming a game RomM no longer has counts as no answer. */
    private fun answered(
        game: LocalGame,
        catalog: RommCatalog,
        answers: MatchAnswers,
    ): MatchResult? {
        if (game.path !in answers.byPath) return null
        val id = answers.byPath[game.path]
        return if (id ==
            null
        ) {
            MatchResult.NotInRomm
        } else {
            catalog.byId(id)?.let { MatchResult.Matched(it, MatchedBy.ANSWER) }
        }
    }

    private fun byHash(roms: List<CatalogRom>): MatchResult? =
        when (roms.size) {
            0 -> null
            1 -> MatchResult.Matched(roms.single(), MatchedBy.HASH)
            else -> MatchResult.Several(roms)
        }

    /**
     * A RomM game on the same platform with the same name. A region both name must agree, and so must
     * a title ID both know.
     */
    private fun byTitle(
        game: LocalGame,
        catalog: RommCatalog,
    ): MatchResult {
        val platform = game.platform ?: game.identity?.platform
        val name = game.path.substringAfterLast('/')
        val key = TitleKey.of(name)
        val regions = TitleKey.regions(name)
        val titleId = game.identity?.titleId.orEmpty()
        val found =
            if (platform == null || key.isEmpty()) {
                emptyList()
            } else {
                catalog.onPlatform(platform).filter { rom ->
                    key in listOfNotNull(rom.name, rom.fsName).map(TitleKey::of) &&
                        sameRegion(regions, rom) &&
                        (
                            titleId.isEmpty() ||
                                rom.titleId.isNullOrEmpty() ||
                                rom.titleId.equals(titleId, ignoreCase = true)
                        )
                }
            }
        return when (found.size) {
            0 -> MatchResult.NotInRomm
            1 -> MatchResult.Matched(found.single(), MatchedBy.TITLE)
            else -> MatchResult.Several(found)
        }
    }

    private fun sameRegion(
        regions: Set<String>,
        rom: CatalogRom,
    ): Boolean {
        val theirs = rom.regions.map { it.lowercase() }.toSet() + TitleKey.regions(rom.fsName)
        return regions.isEmpty() || theirs.isEmpty() || WORLD in regions + theirs || regions.any { it in theirs }
    }

    private fun byIdOrLateHash(
        game: LocalGame,
        catalog: RommCatalog,
    ): MatchResult {
        val identity = game.identity
        val byId =
            identity
                ?.titleId
                ?.takeIf { it.isNotEmpty() }
                ?.let {
                    catalog.byTitleId(
                        identity.platform,
                        it,
                    )
                }.orEmpty()
        val late =
            if (byId.size != 1 && game.hashes == null) {
                ensureHashes(game).hashes?.let { byHash(catalog.byHash(it, game.platform)) }
            } else {
                null
            }
        return when {
            byId.size == 1 -> MatchResult.Matched(byId.single(), MatchedBy.ID)
            late != null -> late
            byId.isEmpty() -> MatchResult.NotInRomm
            else -> MatchResult.Several(byId)
        }
    }

    private companion object {
        const val WORLD = "world"
    }
}
