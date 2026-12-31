package io.github.theprismsystem.savehalla.core.backup

/** What the sync of one emulator is doing now, for the screen that shows the first sync. */
sealed interface SyncStep {
    /** Opens game files to find the games of the saves here. */
    data class Finding(
        val done: Int,
        val total: Int,
    ) : SyncStep

    /** Looks for the files of the games that RomM has saves of. */
    data class InRomm(
        val done: Int,
        val total: Int,
    ) : SyncStep

    /** Reads all of [file], as only that tells which RomM game it is. */
    data class Reading(
        val file: String,
    ) : SyncStep

    /** Collects each save and state, and uploads the ones that changed. */
    data class Sending(
        val done: Int,
        val total: Int,
    ) : SyncStep
}
