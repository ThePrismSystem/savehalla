package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameTarget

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
        val rest = targets.groupBy { it.romId }.values.flatMap { group -> group - keptOf(group, files).toSet() }
        return Settled(rest.flatMap { it.paths }.toSet(), rest.filter { files(it).isNotEmpty() }.map { it.game.path })
    }

    private fun keptOf(
        group: List<GameTarget>,
        files: (GameTarget) -> Set<String>,
    ): List<GameTarget> {
        val surest = group.minOf { it.matchedBy }
        val top = group.filter { it.matchedBy == surest }
        val owners = top.filter { files(it).isNotEmpty() }.distinctBy(files)
        return when (owners.size) {
            0 -> listOf(top.minBy { it.game.path })
            1 -> group.filter { files(it) == files(owners.single()) }
            else -> emptyList()
        }
    }
}
