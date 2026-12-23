package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import kotlinx.serialization.Serializable

/** For each emulator package whose run waits to retry, the game whose upload RomM didn't take. */
@Serializable
data class WaitingUploads(
    val byEmulator: Map<String, String> = emptyMap(),
) {
    fun after(
        pkg: String,
        outcome: BackupOutcome,
    ): WaitingUploads {
        val game = (outcome as? BackupOutcome.Retry)?.game
        return copy(byEmulator = if (game == null) byEmulator - pkg else byEmulator + (pkg to game))
    }
}
