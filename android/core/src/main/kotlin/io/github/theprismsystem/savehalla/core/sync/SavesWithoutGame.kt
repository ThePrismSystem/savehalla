package io.github.theprismsystem.savehalla.core.sync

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

/** Finds the saves of [pkg] that none of the [games] here has. */
internal class SavesWithoutGame(
    private val records: JsonFileStore<SyncRecords>,
    private val catalog: RommCatalog,
    private val definition: EmulatorDefinition,
    private val pkg: String,
    private val games: List<LocalGame>,
) {
    /**
     * Notes the games in RomM that only a save here tells of, so the player can see what isn't backed up. Also notes
     * the names of the other saves without a game: those in [named], those named after a file and those with an ID. A
     * game that synced before is known, though its file is gone.
     */
    fun note(
        areas: List<SaveArea>,
        named: UnknownNames,
    ) {
        val left =
            areas.filterIsInstance<SaveArea.ById>().associate { area ->
                val claims = area.claims()
                claims to claims - games.flatMap { area.claimsOf(it, claims) }.toSet()
            }
        val missing = left.flatMap { (claims, those) -> ownerless(claims, those) }.distinct().sorted()
        val unknown = left.values.flatten().filter { claim -> onPlatforms.none { it.isNamedBy(claim) } }
        val others = named.withoutGame + namedForNone(areas) + unknown.mapNotNull(UnknownSaves::nameOf)
        val synced = syncedNames()
        val withoutGame = others.distinct().filter { it.lowercase() !in synced }.sorted()
        records.noteLists(pkg, missing, UnknownNames(withoutGame, named.ofOtherSystems))
    }

    private fun syncedNames(): Set<String> =
        records
            .read()
            .games
            .filter { (key, game) -> key.pkg == pkg && game.contentHash != null }
            .keys
            .map { stemOf(it.path).lowercase() }
            .toSet()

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

    /** The titles of the RomM games named by [left], unless another save of theirs in [claims] has an owner. */
    private fun ownerless(
        claims: Set<SaveClaim>,
        left: Set<SaveClaim>,
    ): List<String> =
        onPlatforms
            .filter { rom ->
                left.any { rom.isNamedBy(it) } && (claims - left).none { rom.isNamedBy(it) }
            }.map { it.title }
}

/** Notes the games of [pkg] [withoutFile] and its other [saves], unless they are as noted before. */
private fun JsonFileStore<SyncRecords>.noteLists(
    pkg: String,
    withoutFile: List<String>,
    saves: UnknownNames,
) {
    fun Map<String, List<String>>.with(names: List<String>) = if (names.isEmpty()) this - pkg else this + (pkg to names)

    fun SyncRecords.noted() =
        copy(
            withoutFile = this.withoutFile.with(withoutFile),
            savesWithoutGame = savesWithoutGame.with(saves.withoutGame),
            savesOfOtherSystems = savesOfOtherSystems.with(saves.ofOtherSystems),
        )
    val now = read()
    if (now.noted() != now) update { it.noted() }
}

internal fun CatalogRom.isNamedBy(claim: SaveClaim): Boolean {
    val id = TitleIds.of(this).orEmpty()
    return id.isNotEmpty() && listOfNotNull(id, asciiOfHex(id)).any { claim.names(it) }
}
