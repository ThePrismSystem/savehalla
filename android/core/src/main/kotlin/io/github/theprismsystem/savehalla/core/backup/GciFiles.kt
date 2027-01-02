package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity

/** Whether the file at [path] is the save of another maker's game with this game's ID. */
internal fun GameTarget.isOfOtherMaker(path: String): Boolean = game.identity?.isOfOtherMaker(path) == true

/**
 * As the other [isOfOtherMaker]. Dolphin calls a file in a GCI folder `<maker>-<ID>-<name>.gci`
 * (GCMemcardDirectory.cpp), and sigil takes each with the game's ID for the game's.
 */
internal fun GameIdentity.isOfOtherMaker(path: String): Boolean {
    val (theirs, id) = GCI.find(path)?.destructured ?: return false
    return maker != null && id.equals(saveId, ignoreCase = true) && !theirs.equals(maker, ignoreCase = true)
}

/** As [isOfOtherMaker], for the real path of a file in whichever folder Dolphin has its GCI files. */
internal fun GameTarget.isGciOfOtherMaker(path: String): Boolean =
    isOfOtherMaker("Card A/${path.substringAfterLast('/')}")

/** The ID of the GameCube game whose save in a GCI folder is at [path]. */
internal fun gciIdOf(path: String): String? = GCI.find(path)?.groupValues?.last()

private val GCI = Regex("""Card [AB]/([A-Z0-9]{2})-([A-Z0-9]{4})-[^/]*\.gci$""", RegexOption.IGNORE_CASE)
