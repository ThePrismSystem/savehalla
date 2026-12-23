package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import java.io.File

/** Puts a save unit from RomM back in the emulator's save root: sigil's restore. */
interface SaveRestorer {
    fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult
}

/** [collect] names the game and save root; [overwriteLocal] replaces saves changed since the last sync. */
data class RestoreRequest(
    val collect: CollectRequest,
    val overwriteLocal: Boolean,
)

sealed interface RestoreResult {
    /** [state] is sigil's to store, as after a collect. */
    class Restored(
        val contentHash: String,
        val state: ByteArray,
    ) : RestoreResult

    /** The saves on the device changed since the last sync; nothing was written. */
    data object Conflict : RestoreResult

    /** Sigil refused; only [IO] can have left some files written. */
    data class Refused(
        val code: String,
        val problem: String?,
    ) : RestoreResult

    companion object {
        const val IO = "IO"
    }
}
