package io.github.theprismsystem.savehalla.core.backup

/**
 * For emulators that name a game's memory card after the game's title (DuckStation's default).
 * Finds the card holding the game's title ID and gives the content path sigil needs to name it.
 */
object CardTitles {
    private val CARD = Regex("""^memcards/(.+)_1\.mcd$""")
    private const val SHARED = "shared_card"
    private val REGION = Regex("""\([^()]+\)""")

    /**
     * The content path for a game with no card yet. The titles come from DuckStation's game
     * database. It writes them as Redump names its files, with the region, and gives the discs of a
     * set one title. Null for a file named some other way, since DuckStation would never open a
     * card named after it.
     */
    fun guessFor(target: GameTarget): String? {
        val stem = stemOf(target.game.path)
        return (DiscSets.nameWithoutDisc(stem) ?: stem).takeIf { REGION in it }?.let { "$it.cue" }
    }

    /** `<title>.cue` for the card `memcards/<title>_1.mcd` holding the game's saves, or null. */
    fun contentPathFor(
        target: GameTarget,
        cardIds: (String) -> List<String>,
        cards: List<String>,
    ): String? {
        val ids = target.discIds.ifEmpty { listOfNotNull(target.game.identity?.titleId) }.filter { it.isNotEmpty() }
        return cards
            .firstNotNullOfOrNull { card ->
                CARD.matchEntire(card)?.groupValues?.get(1)?.takeIf { title ->
                    title != SHARED &&
                        ids.isNotEmpty() &&
                        cardIds(card).any { owner -> ids.any { owner.equals(it, ignoreCase = true) } }
                }
            }?.let { "$it.cue" }
    }
}
