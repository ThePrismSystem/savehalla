package io.github.theprismsystem.savehalla.core.match

import io.github.theprismsystem.savehalla.core.backup.DiscSets
import io.github.theprismsystem.savehalla.core.library.FileHashes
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

/** The RomM games this names. */
val MatchResult.roms: List<CatalogRom>
    get() =
        when (this) {
            is MatchResult.Matched -> listOf(rom)
            is MatchResult.Several -> candidates
            MatchResult.NotInRomm -> emptyList()
        }

/**
 * Finds a local game in RomM: the player's answer first, then the file's hash, then its game ID on
 * the same platform, then its name. A file too large to hash during the scan is hashed only when the
 * ID gives no single answer. A playlist or sheet never goes by its hash, as [LocalGame.isSheet] says.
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
    ): MatchResult {
        answered(game, catalog, answers)?.let { return it }
        // What its hash says is settled once it has one. A sheet has none to go by.
        val isHashed = game.hashes != null || game.isSheet
        return game.hashes?.let { byHash(game, it, catalog) }
            ?: (if (thorough || isHashed) null else sameFile(game, catalog))
            ?: if (!thorough && !isHashed && TitleIds.areOn(game.platform)) {
                byIdOrName(game, catalog)
            } else {
                byIdOrLateHash(game, catalog).let { if (it == MatchResult.NotInRomm) byTitle(game, catalog) else it }
            }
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
        val name = game.fileName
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
        val ids = all.filter { it.fsName == game.fileName }.takeIf { it.size == 1 } ?: all
        val found = matchOf(ids, MatchedBy.ID) ?: byTitle(game, catalog)
        val hashTells =
            when (found) {
                MatchResult.NotInRomm -> catalog.mayHoldUnnamed(game)
                else -> ids.size > 1 && ids.any { it.hasSizeOf(game) }
            }
        return (if (hashTells) byLateHash(game, catalog) else null) ?: found
    }

    /** An answer naming a game RomM no longer has counts as no answer. */
    private fun answered(
        game: LocalGame,
        catalog: RommCatalog,
        answers: MatchAnswers,
    ): MatchResult? {
        if (game.path !in answers.byPath) return null
        val id = answers.byPath[game.path]
        return if (id == null) {
            MatchResult.NotInRomm
        } else {
            catalog.byId(id)?.let { MatchResult.Matched(it, MatchedBy.ANSWER) }
        }
    }

    private fun byHash(
        game: LocalGame,
        hashes: FileHashes,
        catalog: RommCatalog,
    ): MatchResult? =
        if (game.isSheet) {
            null
        } else {
            matchOf(catalog.byHash(hashes, game.platform).filter { mayBe(game, it) }, MatchedBy.HASH)
        }

    private fun byLateHash(
        game: LocalGame,
        catalog: RommCatalog,
    ): MatchResult? = ensureHashes(game).hashes?.let { byHash(game, it, catalog) }

    /**
     * A RomM game on the same platform with the same name. A region both name must agree, and so must
     * a title ID both know, unless the file is one disc of a set.
     */
    private fun byTitle(
        game: LocalGame,
        catalog: RommCatalog,
    ): MatchResult {
        val platform = game.platform ?: game.identity?.platform
        val key = TitleKey.of(game.fileName)
        val regions = Regions.inName(game.fileName)
        val id = idOf(game)
        val found =
            if (platform == null || key.isEmpty()) {
                emptyList()
            } else {
                catalog.titled(platform, key).filter { rom ->
                    !TitleIds.isAddOn(rom) &&
                        Regions.canBeSame(regions, rom.allRegions) &&
                        (
                            id.isEmpty() ||
                                TitleIds.of(rom).let { it == null || it.equals(id, ignoreCase = true) } ||
                                isDiscOf(game, rom)
                        )
                }
            }
        return matchOf(found.withFiles(), MatchedBy.TITLE) ?: MatchResult.NotInRomm
    }

    /** Whether [game] is the sheet of a disc in the set [rom], which has the ID of another disc of it. */
    private fun isDiscOf(
        game: LocalGame,
        rom: CatalogRom,
    ): Boolean {
        val isOneOfASet = game.isSheet && rom.sizes.size > 1 && DiscSets.nameWithoutDisc(game.fileName) != null
        return isOneOfASet && ensureHashes(game).hashes?.let { it.md5 in rom.hashes || it.sha1 in rom.hashes } == true
    }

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
        val isLate = byId.size != 1 && game.hashes == null && !game.isSheet && catalog.mayHold(game)
        return (if (isLate) byLateHash(game, catalog) else null)
            ?: matchOf(byId, MatchedBy.ID)
            ?: MatchResult.NotInRomm
    }

    companion object {
        /**
         * Whether [rom]'s file can be [game], whatever its hash or name says: not for a sheet, and not when both
         * have an ID and these differ. RomM has one ID for a game of several files, such as the discs of a set.
         */
        internal fun mayBe(
            game: LocalGame,
            rom: CatalogRom,
        ): Boolean {
            val id = idOf(game).plain()
            val theirs = TitleIds.of(rom).orEmpty().plain()
            return !game.isSheet && (id.isEmpty() || theirs.isEmpty() || id == theirs || rom.sizes.size > 1)
        }

        /** [this] without what only some write in an ID, such as its hyphen. */
        private fun String.plain() = filter { it.isLetterOrDigit() }.lowercase()

        private fun matchOf(
            roms: List<CatalogRom>,
            by: MatchedBy,
        ): MatchResult? =
            when (roms.size) {
                0 -> null
                1 -> MatchResult.Matched(roms.single(), by)
                else -> MatchResult.Several(roms)
            }

        /** The game's ID, from its file or else its file's name. Empty when neither says. */
        private fun idOf(game: LocalGame): String =
            game.identity?.titleId?.takeIf { it.isNotEmpty() }
                ?: game.platform?.let { TitleIds.inName(it, game.fileName) }.orEmpty()

        private val LocalGame.fileName get() = path.substringAfterLast('/')
    }
}
