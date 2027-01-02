package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.sync.DocumentTree

/**
 * The games among [placed] that RetroArch gives the same files, since it names saves and save states after the
 * game's file. Nothing tells whose such a file is.
 */
internal class SharedNames(
    placed: List<Placed>,
) {
    /** The games, by path, of each save name that more than one has. */
    val saves: List<Set<String>> =
        placed
            .filter { CoreSaves.namesAfterFile(it.place.core, it.place.options) }
            .sharing { it.saves }

    /** The games whose states alone have one name. */
    val states: Set<String> = placed.sharing { it.states }.flatten().toSet() - saves.flatten().toSet()

    private fun List<Placed>.sharing(folder: (Placement) -> String): List<Set<String>> =
        // Android's storage doesn't tell letter case apart.
        groupBy { folder(it.place).lowercase() to stemOf(it.content).lowercase() }
            .values
            .map { games -> games.map { it.game }.toSet() }
            .filter { games -> games.distinctBy(DocumentTree::real).size > 1 }
}

/**
 * The games of [all], by path, that have a save name in common with another game. Two files of one RomM game can
 * share a save.
 */
internal fun CorePlan.namesakes(all: List<GameTarget>): Set<String> {
    val roms = all.associate { it.game.path to it.romId }
    val shared = (this as? CorePlan.Groups)?.sharedNames.orEmpty()
    return shared
        .filter { games -> games.map(roms::get).distinct().size > 1 }
        .flatten()
        .filter { it in roms }
        .toSet()
}
