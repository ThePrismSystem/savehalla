package io.github.theprismsystem.savehalla.core.backup

/** The memory cards in a [listing]. One that is a folder has files below it. */
internal class ListedCards(
    listing: List<String>,
) {
    private val names = listing.flatMap { it.split('/') }.filter(SaveLocator::isCard).distinct()

    /**
     * What the file of the [card] in a setting is really called. Android's storage takes `Mcd001.ps2` and
     * `mcd001.ps2` for one file, and so do the emulators. Sigil would take the card for a missing one, and write a
     * new one in its place.
     */
    fun nameOf(card: String): String =
        card.takeIf { it in names } ?: names.firstOrNull { it.equals(card, ignoreCase = true) } ?: card
}
