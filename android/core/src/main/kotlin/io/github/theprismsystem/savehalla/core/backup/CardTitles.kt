package io.github.theprismsystem.savehalla.core.backup

/**
 * For emulators that name a game's memory card after the game's title (DuckStation's default):
 * finds the card holding the game's title ID and gives the content path sigil needs to name it.
 */
object CardTitles {
    private val CARD = Regex("""^memcards/(.+)_1\.mcd$""")
    private const val SHARED = "shared_card"

    /** `<title>.cue` for the card `memcards/<title>_1.mcd` holding the game's saves, or null. */
    fun contentPathFor(
        target: GameTarget,
        cardIds: (String) -> List<String>,
        cards: List<String>,
    ): String? {
        val titleId =
            target.game.identity
                ?.titleId
                .orEmpty()
        return cards
            .firstNotNullOfOrNull { card ->
                CARD.matchEntire(card)?.groupValues?.get(1)?.takeIf { title ->
                    title != SHARED &&
                        titleId.isNotEmpty() &&
                        cardIds(card).any { it.equals(titleId, ignoreCase = true) }
                }
            }?.let { "$it.cue" }
    }
}
