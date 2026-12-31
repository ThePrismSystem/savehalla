package io.github.theprismsystem.savehalla.core.setup

import io.github.theprismsystem.savehalla.core.library.ScanProgress
import io.github.theprismsystem.savehalla.core.status.StatusRow

/** How far the first sync of the [emulators] is, and what it has to ask once it's [finished]. */
data class FirstSync(
    /** The scan of the game folders under way, if any. */
    val scan: ScanProgress? = null,
    val emulators: Int = 0,
    /** How many of [emulators] have had their first try. One may try again later, as when RomM is down. */
    val synced: Int = 0,
    val finished: Boolean = false,
    val questions: List<StatusRow> = emptyList(),
) {
    /** The first question not among those [asked] before, by [StatusRow.key]. */
    fun nextAfter(asked: Set<String>): StatusRow? = questions.firstOrNull { it.key !in asked }
}
