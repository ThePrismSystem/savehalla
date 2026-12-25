package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.Refusal
import java.io.File

/** Puts a save unit from RomM back in the emulator's save root: sigil's restore. */
interface SaveRestorer {
    fun restore(
        request: RestoreRequest,
        unit: File,
    ): RestoreResult
}

/**
 * [collect] names the game and save root; [overwriteLocal] replaces saves changed since the last sync.
 * [unitName] is the unit's file name as RomM has it, which places a lone cartridge, VMU or controller
 * pak save. [note] hears the full path of each file just before the restore writes it.
 */
data class RestoreRequest(
    val collect: CollectRequest,
    val overwriteLocal: Boolean,
    val unitName: String? = null,
    val note: (String) -> Unit = {},
)

sealed interface RestoreResult {
    /** [state] is sigil's to store, as after a collect. */
    class Restored(
        val contentHash: String,
        val state: ByteArray,
    ) : RestoreResult

    /** The saves on the device changed since the last sync; nothing was written. */
    data object Conflict : RestoreResult

    /** Sigil refused. After [Refusal.Io], or once [RestoreRequest.note] has heard of a file, some may be written. */
    data class Refused(
        val why: Refusal,
    ) : RestoreResult
}
