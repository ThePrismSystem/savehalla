package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.stemOf

/** What to say of [games] whose restore stopped partway and whose safety copy can't be used any more. */
internal fun lostCopiesNote(games: List<String>): String =
    "A restore of ${games.joinToString(", ", transform = ::stemOf)} stopped partway, and the copy kept of the " +
        "save from before it is gone. Check that save, and restore an older version if it's damaged."

/** Which memory cards held up a run. [pulls] adds that two-way sync waits. */
internal fun unreadableCardsNote(
    cards: Map<String, String>,
    pulls: Boolean,
): String {
    val named = cards.entries.joinToString(", ") { (path, reason) -> "$path ($reason)" }
    val note = "SaveHalla can't read the memory card $named, so the saves on it aren't backed up"
    return if (pulls) "$note, and two-way sync waits until it can read it." else "$note."
}

internal fun unreadFolder(folder: String) = "SaveHalla couldn't read every file in $folder."

/** Why some of [root]'s saves may be missing from a run. [pulls] adds that two-way sync waits. */
internal fun truncatedNote(
    root: String,
    pulls: Boolean,
): String {
    val note =
        "SaveHalla couldn't read every file in $root. It reads up to 20,000 and skips any it can't open. " +
            "Saves there may not be backed up"
    return if (pulls) "$note, and two-way sync waits until it can read them all." else "$note."
}
