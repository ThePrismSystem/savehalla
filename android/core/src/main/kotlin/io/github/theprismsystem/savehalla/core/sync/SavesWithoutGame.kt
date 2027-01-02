package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveClaim
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnknownNames
import io.github.theprismsystem.savehalla.core.backup.UnknownSaves
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.asciiOfHex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.title
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * Finds the saves of [pkg] that none of the [games] here has. [namelessIn] gives the RomM games that the files
 * without a readable ID may be.
 */
internal class SavesWithoutGame(
    private val records: JsonFileStore<SyncRecords>,
    private val catalog: RommCatalog,
    private val definition: EmulatorDefinition,
    private val pkg: String,
    private val games: List<LocalGame>,
    private val namelessIn: (SaveArea.ById) -> List<CatalogRom>,
) {
    /**
     * Notes the games in RomM that only a save here tells of, so the player can see what isn't backed up. Also notes
     * the names of the other saves without a game: those in [named], those named after a file and those with an ID. A
     * game whose save synced before is known, though its file is gone. One that a file here may be has a row of its
     * own.
     */
    fun note(
        areas: List<SaveArea>,
        named: UnknownNames,
    ) {
        val left =
            areas.filterIsInstance<SaveArea.ById>().associate { area ->
                val claims = area.claims()
                area to claims - games.flatMap { area.claimsOf(it, claims) }.toSet()
            }
        val synced = records.read().games.filter { (key, game) -> key.pkg == pkg && game.hasSyncedSave }
        val missing = left.flatMap { (area, those) -> missingIn(area, those, synced.values) }.distinct().sorted()
        val unknown = left.values.flatten().filter { claim -> onPlatforms.none { it.isNamedBy(claim) } }
        val others = named.withoutGame + namedForNone(areas) + unknown.mapNotNull(UnknownSaves::nameOf)
        val names = synced.keys.map { stemOf(it.path).lowercase() }.toSet()
        val withoutGame = others.distinct().filter { it.lowercase() !in names }.sorted()
        records.noteLists(pkg, missing, UnknownNames(withoutGame, named.ofOtherSystems))
    }

    /** The titles of the RomM games that the saves [left] in [area] are of, without those [synced]. */
    private fun missingIn(
        area: SaveArea.ById,
        left: Set<SaveClaim>,
        synced: Collection<GameRecord>,
    ): List<String> {
        val known = synced.map { it.romId }.toSet()
        val missing = ownerless(area.claims(), left).filter { it.id !in known }
        val told = if (missing.isEmpty()) emptySet() else namelessIn(area).map { it.id }.toSet()
        return missing.filter { it.id !in told }.map { it.title }
    }

    /** The names of the saves in the [areas] named after games' files that no game here has. */
    private fun namedForNone(areas: List<SaveArea>): List<String> {
        // RetroArch's planner looks through all of its folders, not just those of the cores with a game.
        if (definition.perCore) return emptyList()
        val folders = games.map { it.path.substringBeforeLast('/') }.toSet()
        return areas.filterIsInstance<SaveArea.ByName>().filter { it.folder !in folders }.flatMap { area ->
            area.withoutGame(games)
        }
    }

    private val onPlatforms by lazy { definition.platforms.flatMap(catalog::onPlatform).distinct() }

    /** The RomM games named by [left], unless another save of theirs in [claims] has an owner. */
    private fun ownerless(
        claims: Set<SaveClaim>,
        left: Set<SaveClaim>,
    ): List<CatalogRom> =
        onPlatforms.filter { rom ->
            left.any { rom.isNamedBy(it) } && (claims - left).none { rom.isNamedBy(it) }
        }
}

/** Notes the games of [pkg] [withoutFile] and its other [saves]. */
private fun JsonFileStore<SyncRecords>.noteLists(
    pkg: String,
    withoutFile: List<String>,
    saves: UnknownNames,
) {
    fun Map<String, List<String>>.with(names: List<String>) = if (names.isEmpty()) this - pkg else this + (pkg to names)

    update { all ->
        all.copy(
            withoutFile = all.withoutFile.with(withoutFile),
            savesWithoutGame = all.savesWithoutGame.with(saves.withoutGame),
            savesOfOtherSystems = all.savesOfOtherSystems.with(saves.ofOtherSystems),
        )
    }
}

internal fun CatalogRom.isNamedBy(claim: SaveClaim): Boolean {
    val id = TitleIds.of(this).orEmpty()
    return id.isNotEmpty() && listOfNotNull(id, asciiOfHex(id)).any { claim.names(it) }
}
