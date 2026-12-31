package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.CatalogRom

sealed interface MatchResult {
    data class Matched(
        val rom: CatalogRom,
        val by: MatchedBy,
    ) : MatchResult

    /** More than one RomM game could be this file. The player chooses. */
    data class Several(
        val candidates: List<CatalogRom>,
    ) : MatchResult

    data object NotInRomm : MatchResult
}

/**
 * This result as the question a sync asks about a file. With several candidates, it asks which RomM
 * game the file is. With one candidate, it asks whether it's this file rather than another whose
 * saves count as that game's.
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
 *
 * On systems whose games all have IDs, the name comes before the hash. The hash is then only for a RomM
 * game of the same size whose ID isn't known. With [thorough], as before a game is sent to RomM, any
 * file RomM may have is hashed.
 */
class Matcher(
    private val thorough: Boolean = false,
    private val ensureHashes: (LocalGame) -> LocalGame,
) {
    fun match(
        game: LocalGame,
        catalog: RommCatalog,
        answers: MatchAnswers,
    ): MatchResult =
        answered(game, catalog, answers) ?: game.hashes?.let { byHash(catalog.byHash(it, game.platform)) }
            ?: (if (thorough || game.hashes != null) null else sameFile(game, catalog))
            ?: if (!thorough && game.hashes == null && TitleIds.areOn(game.platform)) {
                byIdOrName(game, catalog)
            } else {
                byIdOrLateHash(game, catalog).let { if (it == MatchResult.NotInRomm) byTitle(game, catalog) else it }
            }

    /**
     * The only RomM game on [game]'s system whose file has the very name and size of this one, unless their IDs
     * differ or it is an update or DLC. So a disc of several GB needn't be read when RomM has two games with its ID.
     */
    private fun sameFile(
        game: LocalGame,
        catalog: RommCatalog,
    ): MatchResult? {
        val platform = game.identity?.platform ?: game.platform
        val name = game.path.substringAfterLast('/')
        val rom =
            platform
                ?.let { catalog.titled(it, TitleKey.of(name)) }
                ?.singleOrNull { it.fsName == name && it.hasSizeOf(game) && !TitleIds.isAddOn(it) }
                ?: return null
        val id = idOf(game)
        val theirs = TitleIds.of(rom)
        val by = if (theirs.equals(id, ignoreCase = true)) MatchedBy.ID else MatchedBy.TITLE
        return MatchResult.Matched(rom, by).takeIf { by == MatchedBy.ID || theirs == null || id.isEmpty() }
    }

    /** For a system whose games all have IDs. */
    private fun byIdOrName(
        game: LocalGame,
        catalog: RommCatalog,
    ): MatchResult {
        val all = byId(game, catalog)
        // The file RomM has under the very same name is this one.
        val ids = all.filter { it.fsName == game.path.substringAfterLast('/') }.takeIf { it.size == 1 } ?: all
        val found =
            when (ids.size) {
                0 -> byTitle(game, catalog)
                1 -> MatchResult.Matched(ids.single(), MatchedBy.ID)
                else -> MatchResult.Several(ids)
            }
        val hashTells =
            when (found) {
                MatchResult.NotInRomm -> catalog.mayHoldUnnamed(game)
                else -> ids.size > 1 && ids.any { it.hasSizeOf(game) }
            }
        val hashes = if (hashTells) ensureHashes(game).hashes else null
        return hashes?.let { byHash(catalog.byHash(it, game.platform)) } ?: found
    }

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
        val titleId = idOf(game)
        val found =
            if (platform == null || key.isEmpty()) {
                emptyList()
            } else {
                catalog.titled(platform, key).filter { rom ->
                    !TitleIds.isAddOn(rom) &&
                        TitleKey.sameRegion(regions, rom.allRegions) &&
                        (
                            titleId.isEmpty() ||
                                TitleIds.of(rom).let { it == null || it.equals(titleId, ignoreCase = true) }
                        )
                }
            }
        return when (found.size) {
            0 -> MatchResult.NotInRomm
            1 -> MatchResult.Matched(found.single(), MatchedBy.TITLE)
            else -> MatchResult.Several(found)
        }
    }

    /** The game's ID, from its file or else its file's name. Empty when neither says. */
    private fun idOf(game: LocalGame): String =
        game.identity?.titleId?.takeIf { it.isNotEmpty() }
            ?: game.platform?.let { TitleIds.inName(it, game.path.substringAfterLast('/')) }.orEmpty()

    private fun byId(
        game: LocalGame,
        catalog: RommCatalog,
    ): List<CatalogRom> {
        val platform = game.identity?.platform ?: game.platform
        val id = idOf(game)
        return if (platform == null || id.isEmpty()) emptyList() else catalog.byTitleId(platform, id)
    }

    private fun byIdOrLateHash(
        game: LocalGame,
        catalog: RommCatalog,
    ): MatchResult {
        val byId = byId(game, catalog)
        val late =
            if (byId.size != 1 && game.hashes == null && catalog.mayHold(game)) {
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
}
