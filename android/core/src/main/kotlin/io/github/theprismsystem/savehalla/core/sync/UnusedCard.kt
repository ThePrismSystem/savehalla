package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.definitions.unreadNotes
import io.github.theprismsystem.savehalla.core.library.GameIdentity

/** The card that version 0.1.0-beta.1 could make for an emulator with no card in use, which then ignores it. */
private const val UNUSED_CARD = "no card in use.ps2"

/** What to tell the player about saves among [files], paths below the save root, that one of the two skips. */
internal fun EmulatorRun.unreadNotes(files: List<String>): List<String> {
    val isUnused = definition.hasNoCard(definition.withCards(options)) && files.any(::isUnusedCard)
    return definition.unreadNotes(files) + listOfNotNull(unusedCard(definition.name).takeIf { isUnused })
}

/** Why no save can go to [game] now: the emulator has no memory card in use. Null when it has one, or needs none. */
internal fun EmulatorRun.noCardFor(game: GameIdentity): String? {
    val name = definition.name
    return when {
        !definition.hasNoCard(optionsFor(game)) -> null
        listing.any(::isUnusedCard) -> unusedCard(name)
        else ->
            "$name has no memory card in use, so this save can't go to it. Start a game in $name once, or pick a " +
                "memory card in it, then sync again."
    }
}

private fun isUnusedCard(path: String) = path.substringAfterLast('/') == UNUSED_CARD

private fun unusedCard(name: String) =
    "$name uses no memory card, and the saves that SaveHalla downloaded are on the card \"$UNUSED_CARD\". " +
        "Select that card in $name."
