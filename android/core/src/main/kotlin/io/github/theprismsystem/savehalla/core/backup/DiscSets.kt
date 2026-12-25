package io.github.theprismsystem.savehalla.core.backup

/**
 * Discs of one game kept as separate files, such as `Game (Disc 1).chd` and `Game (Disc 2).chd`. RomM has
 * them as one game, and the game saves under its first disc's ID whichever disc is in, so they sync as one.
 */
object DiscSets {
    private val DISC = Regex("""\s*[(\[](?:disc|disk|cd)\s*(\d+|[a-d])(?:\s*of\s*\d+)?[)\]]""", RegexOption.IGNORE_CASE)

    /** [name] without its disc number, or null for a name that has none. */
    fun nameWithoutDisc(name: String): String? = DISC.find(name)?.let { name.removeRange(it.range) }

    /**
     * [targets], with the discs of a set that match one RomM game as one target under the first disc's
     * path. Two files of the same disc are no set: each may have saves of its own.
     */
    fun join(targets: List<GameTarget>): List<GameTarget> =
        targets
            .groupBy { it.romId to nameWithoutDisc(stemOf(it.game.path))?.lowercase() }
            .flatMap { (key, discs) -> if (key.second == null) discs else joined(discs) }

    private fun joined(discs: List<GameTarget>): List<GameTarget> {
        val ordered = discs.sortedBy { numberOf(it).padStart(DIGITS, '0') }
        if (ordered.size == 1 || ordered.distinctBy(::numberOf).size != ordered.size) return discs
        val surest = ordered.minOf { it.matchedBy }
        return listOf(ordered.first().copy(matchedBy = surest, otherDiscs = ordered.drop(1).map { it.game }))
    }

    private fun numberOf(target: GameTarget): String =
        DISC
            .find(stemOf(target.game.path))
            ?.groupValues
            ?.get(1)
            .orEmpty()
            .lowercase()

    private const val DIGITS = 3
}
