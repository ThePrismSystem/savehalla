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
    ) : EmulatorProblem
}

/** What this run of the emulator [name] says of its problem. */
fun SyncResult.problemOf(name: String): EmulatorProblem =
    when (this) {
        is SyncResult.Ran ->
            // A run that fell back to a backup says why until a full run clears it.
            fallback?.let { EmulatorProblem.Noted(it) }
                ?: if (outcome is BackupOutcome.Done) EmulatorProblem.Gone else EmulatorProblem.Unchanged
        is SyncResult.Skipped ->
            when (reason) {
                SkipReason.NO_SAVE_ROOT ->
                    EmulatorProblem.Noted(
                        "SaveHalla can't find where $name keeps its saves. " +
                            "Finish its setup and start a game in it once",
                    )
                SkipReason.SYNCS_ITSELF -> EmulatorProblem.Gone
                else -> EmulatorProblem.Unchanged
            }
    }
