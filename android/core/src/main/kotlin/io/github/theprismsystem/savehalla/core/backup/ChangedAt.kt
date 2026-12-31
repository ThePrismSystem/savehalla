package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.Played

/** When the latest of these files changed. Null for none. */
fun Map<String, FileEntry>.changedAtMs(): Long? = values.maxOfOrNull { it.mtimeMs }

/**
 * When the game was last played in [emulator], from the save's [files] before their upload. Files that a restore
 * wrote have the time of that restore, which says nothing of it.
 */
internal fun GameRecord?.playedIn(
    emulator: String,
    files: Map<String, FileEntry>,
): Played? =
    files
        .changedAtMs()
        ?.takeIf { this?.putBackHere != true && it > (this?.pulledAtMs ?: 0) }
        ?.let { Played(it, emulator) }
