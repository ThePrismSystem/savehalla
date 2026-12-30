package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SaveClaim
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.TitleIds
import io.github.theprismsystem.savehalla.core.match.TitleKey
import io.github.theprismsystem.savehalla.core.match.titleKeys

/** Finds the ID of a Switch game whose file doesn't give it. */
internal class UnnamedGames(
    private val shelf: GameShelf,
    private val catalog: RommCatalog,
    private val definition: EmulatorDefinition,
) {
    /**
     * The games that one of the saves [left] in [area] is of, with those saves. The ID is in the file's name,
     * or in RomM's game, an update or a DLC of the same title. It counts only when no other ID and no other
     * file has that title.
     */
    fun name(
        left: Set<SaveClaim>,
        area: SaveArea.ById,
    ): Map<LocalGame, List<SaveClaim>> {
        if (left.isEmpty() || definition.platforms.none { PlatformSlugs.same(it, SWITCH) }) return emptyMap()
        val ids = idsByTitle()
        val titles = shelf.all.groupBy { TitleKey.ofRelease(it.fileName) }
        val named =
            shelf.all.filter { it.identity == null && !shelf.isUnread(it) }.mapNotNull { file ->
                val title = TitleKey.ofRelease(file.fileName)
                val theirs = ids[title].orEmpty().takeIf { titles[title]?.size == 1 }
                (TitleIds.inName(SWITCH, file.fileName) ?: theirs?.singleOrNull())
                    ?.uppercase()
                    ?.takeIf { id -> left.any { it.names(id) } }
                    ?.let { shelf.name(file, GameIdentity(SWITCH, it, it, it, 0)) }
            }
        return named.associateWith { area.claimsOf(it, left) }
    }

    /** The IDs known for each title: RomM's games', and those of the games its and this device's add-ons are for. */
    private fun idsByTitle(): Map<String, Set<String>> {
        val inRomm =
            catalog.onPlatform(SWITCH).flatMap { rom ->
                val addOnOf = TitleIds.gameOfAddOn(rom)
                val titles = if (addOnOf == null) rom.titleKeys else listOf(TitleKey.ofRelease(rom.fsName))
                titles.map { it to (addOnOf ?: TitleIds.of(rom).orEmpty()) }
            }
        return (inRomm + shelf.idsOfAddOns())
            .filter { (_, id) -> id.isNotEmpty() }
            .groupBy({ it.first }, { it.second.uppercase() })
            .mapValues { it.value.toSet() }
    }

    private val LocalGame.fileName get() = path.substringAfterLast('/')

    private companion object {
        /** Its saves are named after nothing but the game's ID, which is all sigil needs to know. */
        const val SWITCH = "switch"
    }
}

/** Whether this save has [id] in its name. */
internal fun SaveClaim.names(id: String): Boolean = (owner ?: path).contains(id, ignoreCase = true)
