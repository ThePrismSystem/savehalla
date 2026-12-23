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

enum class MatchedBy { HASH, ID, ANSWER }

/**
 * Finds a local game in RomM: the player's answer first, then the file's hash, then its game ID on
 * the same platform. A file too large to hash during the scan is hashed only when the ID gives no
 * single answer.
 */
class Matcher(
    private val ensureHashes: (LocalGame) -> LocalGame,
) {
    fun match(
        game: LocalGame,
        catalog: RommCatalog,
        answers: MatchAnswers,
    ): MatchResult =
        answered(game, catalog, answers) ?: game.hashes?.let { byHash(catalog.byHash(it)) }
            ?: byIdOrLateHash(game, catalog)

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
                ensureHashes(game).hashes?.let { byHash(catalog.byHash(it)) }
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
