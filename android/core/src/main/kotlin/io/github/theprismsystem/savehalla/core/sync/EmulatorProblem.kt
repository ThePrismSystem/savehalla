package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome

/** What a run that ended leaves of the problem noted for its emulator. */
sealed interface EmulatorProblem {
    /** The run did all it could, so there's no problem any more. */
    data object Gone : EmulatorProblem

    /** The run can't tell, as it stopped early or didn't start. */
    data object Unchanged : EmulatorProblem

    data class Noted(
        val message: String,
        /** Whether the run finished all the same. */
        val ran: Boolean,
    ) : EmulatorProblem
}

/** What this run says of its emulator's problem. */
fun SyncResult.problemOf(): EmulatorProblem =
    when (this) {
        is SyncResult.Ran ->
            // A run that fell back to a backup says why until a full run clears it.
            fallback?.let { EmulatorProblem.Noted(it, ran = outcome is BackupOutcome.Done) }
                ?: if (outcome is BackupOutcome.Done) EmulatorProblem.Gone else EmulatorProblem.Unchanged
        is SyncResult.Skipped ->
            when (reason) {
                // The Emulators screen says what to do about one without a save folder.
                SkipReason.SYNCS_ITSELF, SkipReason.NO_SAVE_ROOT -> EmulatorProblem.Gone
                else -> EmulatorProblem.Unchanged
            }
    }
