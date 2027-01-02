package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.stemOf

/**
 * Which local files sync when several match one RomM game. RomM keeps one line of saves per game.
 * So two files with saves of their own, such as a game and a hack of it, would replace each
 * other's.
 */
internal object OneFilePerRom {
    /** The files that don't sync, by path, and those among them with saves, which the player is asked about. */
    data class Settled(
        val leftOut: Set<String> = emptySet(),
        val ask: List<String> = emptyList(),
        /** Every file was seen, so this stays so until one changes. */
        val isSure: Boolean = true,
        /**
         * Files that sync only because no save was found for another one of their game, by path. Without a look at
         * everything, that one can have a save too, and then neither syncs until the player has chosen.
         */
        val byAbsence: Set<String> = emptySet(),
    )

    /**
     * [files] gives the save and state files found for a game. Files that share them all, such as
     * the discs of one game on one memory card, all sync. Otherwise the surest match does. Between
     * equals, the only one with saves does. With several of those, none does until the player has
     * chosen.
     */
    fun settle(
        targets: List<GameTarget>,
        files: (GameTarget) -> Set<String>,
    ): Settled {
        val groups = targets.groupBy { it.romId }.values.map { group -> group to keptOf(group, files) }
        val rest = groups.flatMap { (group, kept) -> group - kept.toSet() }
        val byAbsence =
            groups
                .filter { (group, _) -> surestOf(group).any { files(it).isEmpty() } }
                .flatMap { (_, kept) -> kept.filter { files(it).isNotEmpty() } }
        return Settled(
            rest.flatMap { it.paths }.toSet(),
            rest.filter { files(it).isNotEmpty() }.map { it.game.path },
            byAbsence = byAbsence.map { it.game.path }.toSet(),
        )
    }

    private fun surestOf(group: List<GameTarget>): List<GameTarget> {
        val surest = group.minOf { it.matchedBy }
        return group.filter { it.matchedBy == surest }
    }

    private fun keptOf(
        group: List<GameTarget>,
        files: (GameTarget) -> Set<String>,
    ): List<GameTarget> {
        val top = surestOf(group)
        val owners = top.filter { files(it).isNotEmpty() }.distinctBy(files)
        return when (owners.size) {
            0 -> listOf(top.minBy { it.game.path })
            1 -> group.filter { files(it) == files(owners.single()) }
            else -> emptyList()
        }
    }
}

/** That [games] wait although their saves were read, as [OneFilePerRom.Settled.byAbsence] says. Null without any. */
internal fun byAbsenceNote(games: Set<String>): String? =
    games.takeIf { it.isNotEmpty() }?.let {
        "The save of ${it.joinToString(
            ", ",
            transform = ::stemOf,
        )} waits too. Another file of the same game can have " +
            "a save that SaveHalla can't read now."
    }
