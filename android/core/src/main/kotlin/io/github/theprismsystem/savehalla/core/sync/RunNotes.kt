package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.stemOf

private const val STATES_WAIT = "Two-way sync and your save states wait until"

/** Which memory cards held up a run. [pulls] adds that two-way sync waits. */
internal fun unreadableCardsNote(
    cards: Map<String, String>,
    pulls: Boolean,
): String {
    val named = cards.entries.joinToString(", ") { (path, reason) -> "$path ($reason)" }
    val note = "SaveHalla can't read the memory card $named, so the saves on it aren't backed up"
    return if (pulls) "$note. $STATES_WAIT it can read it." else "$note."
}

/** That RetroArch saves in other folders for now, by the folder set in its settings. */
internal fun unusableFoldersNote(folders: Map<String, String>): String =
    folders.entries.joinToString(" ") { (set, used) ->
        "RetroArch can't open $set, so it saves in $used. Choose the folder again in RetroArch's settings, " +
            "under Directory."
    }

/** That what RetroArch keeps on [cards] waits until they are in. */
internal fun missingCardsNote(cards: Set<String>): String =
    "RetroArch keeps saves or states on the SD card ${cards.joinToString(", ")}, which isn't in. They sync again " +
        "when it is."

/** That the games with these save [folders], by game path, wait: other games save in the same folder. */
internal fun sharedFoldersNote(
    emulator: String,
    folders: Map<String, String>,
): String =
    folders.entries.joinToString(" ") { (game, folder) ->
        "The save folder of ${stemOf(game)}, $folder, is used for other games or files too. SaveHalla leaves " +
            "this game's save alone until you choose a folder for only this game in $emulator."
    }

/** What kept a run from some of the saves: a [short] listing, [unreadable] cards, and [shared] folders. */
internal fun placeNotes(
    emulator: String,
    short: String?,
    unreadable: Map<String, String>,
    shared: Map<String, String>,
    pulls: Boolean,
): List<String> =
    listOfNotNull(
        short?.let { truncatedNote(it, pulls) },
        unreadable.takeIf { it.isNotEmpty() }?.let { unreadableCardsNote(it, pulls) },
        shared.takeIf { it.isNotEmpty() }?.let { sharedFoldersNote(emulator, it) },
    )

internal fun unreadFolder(folder: String) = "SaveHalla couldn't read every file in $folder."

/** Why some of [root]'s saves may be missing from a run. [pulls] adds that two-way sync waits. */
internal fun truncatedNote(
    root: String,
    pulls: Boolean,
): String {
    val note =
        "SaveHalla couldn't read every file in $root. It reads up to 20,000 and skips any it can't open. " +
            "Saves there may not be backed up"
    return if (pulls) "$note. $STATES_WAIT it can read them all." else "$note."
}
