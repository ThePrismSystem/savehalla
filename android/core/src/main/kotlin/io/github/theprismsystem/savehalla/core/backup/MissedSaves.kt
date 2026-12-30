package io.github.theprismsystem.savehalla.core.backup

/** Starts the error of a game whose files sigil found no save in. */
internal const val NOT_COLLECTED = "Found save files for this game but couldn't back them up: "

/** Says why nothing was backed up from the files found for a game. [cardIds] gives the title IDs on a card. */
internal class MissedSaves(
    private val cardIds: (String) -> List<String>,
) {
    /**
     * What to tell the player when sigil found none of the game's saves in [files]. That's something when
     * they are cards holding only other games' saves, or files where the emulator keeps saves. An installed
     * game's own files and blank cards are no saves. A volume that every game shares says nothing of this
     * one, unless it has saves that name no game, the [unowned].
     */
    fun why(
        files: Set<String>,
        unowned: List<String>,
    ): String? {
        val own = files.filterNot(SaveLocator::isSharedVolume)
        return if (unowned.isNotEmpty()) UNOWNED.format(unowned.joinToString(", ")) else onCards(own) ?: inFiles(own)
    }

    private fun onCards(files: List<String>): String? {
        val owners = mutableSetOf<String>()
        for (file in files) {
            try {
                owners += cardIds(file)
            } catch (e: UnreadableCard) {
                return UNREADABLE.format(nameOf(file), e.reason)
            }
        }
        return owners.takeIf { it.isNotEmpty() }?.let { OTHERS_CARD + it.joinToString(", ") }
    }

    private fun inFiles(files: List<String>): String? =
        files
            .filter(SaveLocator::isSaveFile)
            .takeIf { it.isNotEmpty() }
            ?.let { NOT_COLLECTED + it.joinToString(", ", transform = ::nameOf) }

    private fun nameOf(path: String) = path.substringAfterLast('/')

    private companion object {
        const val OTHERS_CARD = "The memory card found for this game only holds saves of other games: "
        const val UNREADABLE = "SaveHalla can't read the memory card %s (%s)."
        const val UNOWNED =
            "The shared memory card has saves that SaveHalla can't match to a game: %s. " +
                "In the core's options, choose one memory card for each game."
    }
}
