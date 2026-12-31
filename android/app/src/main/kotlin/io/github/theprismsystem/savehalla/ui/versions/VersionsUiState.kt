package io.github.theprismsystem.savehalla.ui.versions

/**
 * One save in RomM: [atMs] when it was played, or else uploaded. [device] is the device that sent it, or null for
 * this one.
 */
data class VersionRow(
    val id: Int,
    val atMs: Long,
    val device: String?,
)

/** A safety copy on this device, made at [atMs] of the game's save, or of the state in [slot]. */
data class CopyRow(
    val id: String,
    val atMs: Long,
    val slot: Int?,
)

sealed interface VersionsMessage {
    data object Working : VersionsMessage

    data object Restored : VersionsMessage

    data object Unreachable : VersionsMessage

    /** RomM stopped accepting this device's sign-in. */
    data object SignIn : VersionsMessage

    /** The save is a mix until the next sync puts back the one from before. */
    data object Incomplete : VersionsMessage

    data class Running(
        val emulator: String,
    ) : VersionsMessage

    data class Failed(
        val reason: String,
    ) : VersionsMessage
}

/** [rows] are RomM's versions, null while it's asked. [copies] are the safety copies on this device. */
data class VersionsUiState(
    val title: String,
    val rows: List<VersionRow>?,
    val message: VersionsMessage? = null,
    val copies: List<CopyRow> = emptyList(),
)
