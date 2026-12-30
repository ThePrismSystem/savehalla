package io.github.theprismsystem.savehalla.core.backup

/**
 * For emulators that name a game's memory card after the game's title (DuckStation's default).
 * Finds the card holding the game's title ID and gives the content path sigil needs to name it.
 */
object CardTitles {
    private val CARD = Regex("""^memcards/(.+)_1\.mcd$""")
    private const val SHARED = "shared_card"

    /** A revision, a version, or what stands in square brackets. */
    private const val DUMP_TAGS = """(?: ?\((?:Rev [0-9A-Z.]+|v[0-9.]+)\)| ?\[[^\[\]]*])*"""
    private const val REGIONS =
        "USA|Europe|Japan|World|Asia|Korea|China|Taiwan|Australia|Brazil|Canada|" +
            "France|Germany|Italy|Spain|Netherlands|Belgium|Portugal|Greece|Russia|Poland|" +
            "Sweden|Norway|Denmark|Finland|Scandinavia|UK"

    /** A title, its region and its languages, then the dump's own tags, which no title in the database has. */
    private val NAMED =
        Regex("""(.+? \((?:$REGIONS)(?:, (?:$REGIONS))*\)(?: \([A-Z][a-z](?:,[A-Z][a-z])*\))?)""" + DUMP_TAGS)

    /**
     * The content path for a game with no card yet. The titles come from DuckStation's game
     * database. It writes them as Redump names its files, with the region, and gives the discs of a
     * set one title. Tags the dump adds, such as a revision, are left off. Null for a file named some
     * other way, since DuckStation would never open a card named after it.
     */
    fun guessFor(target: GameTarget): String? {
        val stem = stemOf(target.game.path)
        val name = DiscSets.nameWithoutDisc(stem) ?: stem
        return NAMED.matchEntire(name)?.let { "${it.groupValues[1]}.cue" }
    }

    /**
     * `<title>.cue` for the card `memcards/<title>_1.mcd` holding the game's saves, or null. When several of
     * [cards] hold some, it's the one with the title the game should have, else the first.
     */
    fun contentPathFor(
        target: GameTarget,
        cardIds: (String) -> List<String>,
        cards: List<String>,
    ): String? {
        val ids = target.discIds.ifEmpty { listOfNotNull(target.game.identity?.titleId) }.filter { it.isNotEmpty() }
        val named =
            cards
                .mapNotNull { card ->
                    CARD.matchEntire(card)?.groupValues?.get(1)?.takeIf { title ->
                        title != SHARED &&
                            ids.isNotEmpty() &&
                            cardIds(card).any { owner -> ids.any { owner.equals(it, ignoreCase = true) } }
                    }
                }.map { "$it.cue" }
        return guessFor(target).takeIf { it in named } ?: named.firstOrNull()
    }
}
