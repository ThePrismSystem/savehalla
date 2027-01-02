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
     * game whose save synced before is known, though its file is gone, and so is a state that synced. One that a file
     * here may be has a row of its own.
     */
    fun note(
        areas: List<SaveArea>,
        named: UnknownNames,
    ) {
        val mine = records.read().games.filterKeys { it.pkg == pkg }
        val synced = mine.filterValues { it.hasSyncedSave }
        val syncedStates = mine.values.flatMap { it.states.keys }.toSet()
        val byArea =
            areas.filterIsInstance<SaveArea.ById>().map { area ->
                val claims = area.claims()
                val owned = games.flatMap { area.claimsOf(it, claims) }.toSet()
                Ownerless(area, owned, (claims - owned).filter { it.path !in syncedStates })
            }
        val missing = byArea.flatMap { missingIn(it, synced.values) }.distinct().sorted()
        val unknown = byArea.flatMap { it.left }.filter { claim -> onPlatforms.none { it.isNamedBy(claim) } }
        val others = named.withoutGame + namedForNone(areas) + unknown.mapNotNull(UnknownSaves::nameOf)
        val names = synced.keys.map { stemOf(it.path).lowercase() }.toSet()
        val withoutGame = others.distinct().filter { it.lowercase() !in names }.sorted()
        records.noteLists(pkg, missing, UnknownNames(withoutGame, named.ofOtherSystems))
    }

    /** The saves in [area] that are [owned] by a game here, and those [left] that may not be in RomM. */
    private class Ownerless(
        val area: SaveArea.ById,
        val owned: Set<SaveClaim>,
        val left: List<SaveClaim>,
    )

    /** The titles of the RomM games that the saves left in [saves] are of, without those [synced]. */
    private fun missingIn(
        saves: Ownerless,
        synced: Collection<GameRecord>,
    ): List<String> {
        val known = synced.map { it.romId }.toSet()
        // A game with another save that has an owner is here.
        val missing =
            onPlatforms.filter { rom ->
                rom.id !in known && saves.left.any { rom.isNamedBy(it) } && saves.owned.none { rom.isNamedBy(it) }
            }
        val told = if (missing.isEmpty()) emptySet() else namelessIn(saves.area).map { it.id }.toSet()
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
