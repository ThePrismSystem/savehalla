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
        if (left.isEmpty()) return emptyMap()
        val named =
            shelf.all.filter(::isNameless).mapNotNull { file ->
                idsFor(file)
                    .singleOrNull { id -> left.any { it.names(id) } }
                    ?.let { keep(file, it) }
            }
        return named.associateWith { area.claimsOf(it, left) }
    }

    /** Whether [file], which gave no ID itself, has just one by its name or by RomM's game. */
    fun isKnown(file: LocalGame): Boolean = isNameless(file) && idsFor(file).size == 1

    /** [file], with the one ID it can have when it gave none itself. */
    fun identified(file: LocalGame): LocalGame =
        file
            .takeIf(::isNameless)
            ?.let(::idsFor)
            ?.singleOrNull()
            ?.let { keep(file, it) } ?: file

    private fun isNameless(file: LocalGame) = file.identity == null && !shelf.isUnread(file)

    private fun keep(
        file: LocalGame,
        id: String,
    ): LocalGame? = platformOf(file)?.let { shelf.keep(file, file.copy(identity = identityOf(it, id))) }

    /** The system whose saves are named after nothing but the ID, which is all sigil needs to know. */
    private fun platformOf(file: LocalGame): String? =
        PLATFORMS.firstOrNull { platform ->
            PlatformSlugs.anyOf(definition.platforms, platform) &&
                (file.platform == null || PlatformSlugs.same(file.platform, platform))
        }

    private fun identityOf(
        platform: String,
        id: String,
    ): GameIdentity =
        if (platform == WII_U) {
            // As sigil gives it for a game it can read.
            val low = id.lowercase()
            GameIdentity(platform, low, "$WII_U_GAMES/$low", WII_U_GAMES + low, 0)
        } else {
            GameIdentity(platform, id, id, id, 0)
        }

    /** The IDs [file] can have, going by its name, else by its title. */
    private fun idsFor(file: LocalGame): List<String> {
        val platform = platformOf(file) ?: return emptyList()
        val regions = TitleKey.regions(file.fileName)
        val byTitle = {
            titlesOf(file.fileName)
                .filter { titles[it] == 1 }
                .flatMap { known.getValue(platform)[it].orEmpty() }
                .filter { TitleKey.sameRegion(regions, it.regions) }
                .map { it.id }
        }
        return (TitleIds.inName(platform, file.fileName)?.let(::listOf) ?: byTitle())
            .map { it.uppercase() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /** How many of the files have each title. */
    private val titles by lazy {
        shelf.all
            .flatMap { titlesOf(it.fileName) }
            .groupingBy { it }
            .eachCount()
    }

    private val known by lazy { PLATFORMS.associateWith(::idsByTitle) }

    /** The IDs known for each title: RomM's games', and those of the games its and this device's add-ons are for. */
    private fun idsByTitle(platform: String): Map<String, List<Known>> {
        val inRomm =
            catalog.onPlatform(platform).flatMap { rom ->
                val addOnOf = TitleIds.gameOfAddOn(rom)
                val titles = titlesOf(rom.fsName) + if (addOnOf == null) rom.titleKeys else emptyList()
                val id = addOnOf ?: TitleIds.of(rom).orEmpty()
                titles.map { it to Known(id, rom.allRegions) }
            }
        val here =
            shelf.updatesAndDlc.filter { PlatformSlugs.same(it.platform.orEmpty(), platform) }.flatMap { file ->
                titlesOf(file.fileName).map { it to Known(file.titleId, TitleKey.regions(file.fileName)) }
            }
        return (inRomm + here).groupBy({ it.first }, { it.second })
    }

    /** What [name] can be read as, as a title with a hyphen can look like a release name. */
    private fun titlesOf(name: String): Set<String> =
        setOf(TitleKey.of(name), TitleKey.ofRelease(name)).filter { it.isNotEmpty() }.toSet()

    private val LocalGame.fileName get() = path.substringAfterLast('/')

    private companion object {
        const val WII_U = "wiiu"
        const val WII_U_GAMES = "00050000"
        val PLATFORMS = listOf("switch", WII_U)
    }
}

/** Whether this save has [id] in its name. */
internal fun SaveClaim.names(id: String): Boolean =
    (owner ?: SwitchFolders.ownerPart(path)).contains(id, ignoreCase = true)
