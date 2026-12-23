package io.github.theprismsystem.savehalla.core.sync

enum class SyncAction { NOTHING, UPLOAD, DOWNLOAD, CONFLICT }

/**
 * The three-way rule two-way sync decides by: the device's copy, RomM's, and the one both had at
 * the last sync. Equal copies need nothing; a side that is missing or unchanged since the last
 * sync takes the other; when both changed, the player decides.
 */
object SyncDecision {
    fun decide(
        local: String?,
        remote: String?,
        synced: String?,
    ): SyncAction =
        when {
            local == remote -> SyncAction.NOTHING
            local == null -> SyncAction.DOWNLOAD
            remote == null -> SyncAction.UPLOAD
            synced == local -> SyncAction.DOWNLOAD
            synced == remote -> SyncAction.UPLOAD
            else -> SyncAction.CONFLICT
        }
}
