package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome

/** What a run that ended leaves of the problem noted for its emulator. */
sealed interface EmulatorProblem {
    /** The run did all it could, so there's no problem any more. */
    data object Gone : EmulatorProblem

    /** The run can't tell, as it stopped early or didn't start. */
    data object Unchanged : EmulatorProblem

    /** The run finished, and the player should know of [message]. */
    data class Noted(
        val message: String,
    ) : EmulatorProblem
}

/** What this run says of its emulator's problem. */
fun SyncResult.problemOf(): EmulatorProblem =
    when (this) {
        is SyncResult.Ran ->
            when {
                // What it has to tell isn't why it stopped, and the next run tells it too.
                outcome !is BackupOutcome.Done -> EmulatorProblem.Unchanged
                fallback != null -> EmulatorProblem.Noted(fallback)
                else -> EmulatorProblem.Gone
            }
        is SyncResult.Skipped ->
            when (reason) {
                // The Emulators screen says what to do about one without a save folder.
                SkipReason.SYNCS_ITSELF, SkipReason.NO_SAVE_ROOT -> EmulatorProblem.Gone
                else -> EmulatorProblem.Unchanged
            }
    }
