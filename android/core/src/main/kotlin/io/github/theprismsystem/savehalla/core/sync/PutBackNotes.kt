package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.stemOf

/** What to tell the player of the safety copies that waited to go back. Null when there is nothing to say. */
internal fun PutBacks.Done.note(): String? =
    listOfNotNull(
        stopped(lost)?.let {
            "$it, and the backup of the save from before it is gone. Check that save, and restore an older save if " +
                "it's damaged."
        },
        stopped(replaced)?.let {
            "$it, so SaveHalla put back the save from before it. If you played since then, you find that save in " +
                "Status, under Older saves of the game." + cardsNote(cards)
        },
        stopped(playedOn)?.let {
            "$it, and you played since then. The save can be a mix of two saves, so check it in the game. You find " +
                "the save from before the restore in Status, under Older saves of the game."
        },
        stopped(mixed)?.let {
            "$it. The backup from before it also holds saves of other games, so SaveHalla didn't put it back. Check " +
                "that save in the game."
        },
        stopped(cardGone)?.let {
            "$it, and the SD card with the save is not in. The emulator now uses a different folder, so SaveHalla " +
                "syncs the game there. You find the save from before the restore in Status, under Older saves of the " +
                "game."
        },
        stopped(emulatorGone)?.let {
            "$it, and its emulator was no longer on this device when SaveHalla tried to put back the save from " +
                "before it. The save that is there now can be damaged, so check it in the game. You find the save " +
                "from before the restore in Status, under Older saves of the game."
        },
        stopped(onDrive)?.let {
            "$it. SaveHalla can't remove what it wrote to the Xbox drive, so restore the save again."
        },
    ).plus(waiting.map { (game, why) -> waitingNote(game, why) }).takeIf { it.isNotEmpty() }?.joinToString(" ")

/** In each note of a save that waits. */
internal const val STILL_WAITS = "SaveHalla can't put back the save from before it yet"

/** That other games went back too, with the memory [cards] they are on. */
private fun cardsNote(cards: Set<String>): String =
    if (cards.isEmpty()) {
        ""
    } else {
        " The saves of other games on ${cards.joinToString(", ")} went back too. The same older save has them."
    }

private fun waitingNote(
    game: String,
    why: String,
) = "${stopped(listOf(game))}, and $STILL_WAITS ($why). It tries again at " +
    "each sync. Don't play the game until the save is back."

private fun stopped(games: List<String>): String? =
    games.takeIf { it.isNotEmpty() }?.let {
        "A restore of ${it.joinToString(", ", transform = ::stemOf)} stopped partway"
    }
