package io.github.theprismsystem.savehalla.core.setup

import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.library.ScanProgress
import io.github.theprismsystem.savehalla.core.match.CatalogProgress
import io.github.theprismsystem.savehalla.core.status.StatusRow

/** Where the first sync of an emulator is, in the order a list shows them. */
enum class SyncPhase { RUNNING, WAITING, LATER, PROBLEM, DONE }

/** How far the first sync of the emulator [name] is, and what it does now while it runs. */
data class EmulatorProgress(
    val name: String,
    val phase: SyncPhase,
    val step: SyncStep? = null,
)

/** How far the first sync of the [emulators] is, and what it has to ask once it's [finished]. */
data class FirstSync(
    /** The scan of the game folders under way, if any. */
    val scan: ScanProgress? = null,
    /** The read of RomM's list of games under way, if any. It can run beside the [scan]. */
    val listing: CatalogProgress? = null,
    val emulators: Int = 0,
    /** How many of [emulators] have had their first try. One may try again later, as when RomM is down. */
    val synced: Int = 0,
    val finished: Boolean = false,
    /** Each emulator, those that sync now first and those that are done last. */
    val progress: List<EmulatorProgress> = emptyList(),
    val questions: List<StatusRow> = emptyList(),
) {
    /** The first question not among those [asked] before, by [StatusRow.key]. */
    fun nextAfter(asked: Set<String>): StatusRow? = questions.firstOrNull { it.key !in asked }
}
