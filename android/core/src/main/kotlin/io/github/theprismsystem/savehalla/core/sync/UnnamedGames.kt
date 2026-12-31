package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SaveClaim
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.match.TitleKey
import io.github.theprismsystem.savehalla.core.match.allRegions
import io.github.theprismsystem.savehalla.core.match.titleKeys

/** Finds the ID of a Switch game whose file doesn't give it. */
internal class UnnamedGames(
    private val shelf: GameShelf,
    private val catalog: RommCatalog,
    private val definition: EmulatorDefinition,
) {
    /** An [id] known for the games of one title, and their [regions]. */
    private class Known(
        val id: String,
        val regions: Set<String>,
    )

    /**
     * The games that one of the saves [left] in [area] is of, with those saves. The ID is in the file's name,
     * or in RomM's game, an update or a DLC of the same title and region. It counts only when no other file
     * has that title, and no other ID with that title is on a save.
     */
    fun name(
        left: Set<SaveClaim>,
        area: SaveArea.ById,
    ): Map<LocalGame, List<SaveClaim>> {
        if (left.isEmpty() || definition.platforms.none { PlatformSlugs.same(it, SWITCH) }) return emptyMap()
        val known = idsByTitle()
        val titles =
            shelf.all
                .flatMap { titlesOf(it.fileName) }
                .groupingBy { it }
                .eachCount()
        val named =
            shelf.all.filter { it.identity == null && !shelf.isUnread(it) }.mapNotNull { file ->
                val regions = TitleKey.regions(file.fileName)
                val byTitle =
                    titlesOf(file.fileName)
                        .filter { titles[it] == 1 }
                        .flatMap { known[it].orEmpty() }
                        .filter { TitleKey.sameRegion(regions, it.regions) }
                        .map { it.id }
                (TitleIds.inName(SWITCH, file.fileName)?.let(::listOf) ?: byTitle)
                    .map { it.uppercase() }
                    .distinct()
                    .singleOrNull { id -> id.isNotEmpty() && left.any { it.names(id) } }
                    ?.let { file.copy(identity = GameIdentity(SWITCH, it, it, it, 0)) }
                    ?.let { shelf.keep(file, it) }
            }
        return named.associateWith { area.claimsOf(it, left) }
    }

    /** The IDs known for each title: RomM's games', and those of the games its and this device's add-ons are for. */
    private fun idsByTitle(): Map<String, List<Known>> {
        val inRomm =
            catalog.onPlatform(SWITCH).flatMap { rom ->
                val addOnOf = TitleIds.gameOfAddOn(rom)
                val titles = titlesOf(rom.fsName) + if (addOnOf == null) rom.titleKeys else emptyList()
                val id = addOnOf ?: TitleIds.of(rom).orEmpty()
                titles.map { it to Known(id, rom.allRegions) }
            }
        val here =
            shelf.updatesAndDlc.flatMap { file ->
                titlesOf(file.fileName).map { it to Known(file.titleId, TitleKey.regions(file.fileName)) }
            }
        return (inRomm + here).groupBy({ it.first }, { it.second })
    }

    /** What [name] can be read as, as a title with a hyphen can look like a release name. */
    private fun titlesOf(name: String): Set<String> =
        setOf(TitleKey.of(name), TitleKey.ofRelease(name)).filter { it.isNotEmpty() }.toSet()

    private val LocalGame.fileName get() = path.substringAfterLast('/')

    private companion object {
        /** Its saves are named after nothing but the game's ID, which is all sigil needs to know. */
        const val SWITCH = "switch"
    }
}

/** Whether this save has [id] in its name. */
internal fun SaveClaim.names(id: String): Boolean =
    (owner ?: SwitchFolders.ownerPart(path)).contains(id, ignoreCase = true)
