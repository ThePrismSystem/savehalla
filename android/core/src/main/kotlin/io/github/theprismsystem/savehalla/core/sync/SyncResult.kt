package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome

sealed interface SyncResult {
    /**
     * [needsAnswer] holds the paths of games that match several RomM games. [pulled] counts what
     * came down from RomM, and [deferred] the games whose newer copy waits for the emulator to
     * close.
     */
    data class Ran(
        val outcome: BackupOutcome,
        val needsAnswer: List<String>,
        val pulled: Int = 0,
        val deferred: List<String> = emptyList(),
        /** Why only a backup ran, when RomM wouldn't list its saves for two-way sync. */
        val fallback: String? = null,
    ) : SyncResult {
        /** This result with [note] ahead of whatever else the player hears of the run. */
        fun telling(note: String) = copy(fallback = listOfNotNull(note, fallback).joinToString(" "))
    }

    /** [note] is for the player all the same, as of a save that went back before the run stopped. */
    data class Skipped(
        val reason: SkipReason,
        val note: String? = null,
    ) : SyncResult

    companion object {
        /** Runs of one emulator's core groups as one: counts added up, and the first that didn't finish decides. */
        fun merge(
            runs: List<Ran>,
            needsAnswer: List<String>,
        ): Ran {
            val stopped = runs.map { it.outcome }.firstOrNull { it !is BackupOutcome.Done }
            val done = runs.map { it.outcome }.filterIsInstance<BackupOutcome.Done>()
            val outcome = stopped ?: BackupOutcome.Done(done.sumOf { it.uploaded }, done.sumOf { it.unchanged })
            val fallback =
                runs
                    .mapNotNull { it.fallback }
                    .distinct()
                    .joinToString(" ")
                    .ifEmpty { null }
            return Ran(outcome, needsAnswer, runs.sumOf { it.pulled }, runs.flatMap { it.deferred }, fallback)
        }
    }
}

/** NO_SAVE_ROOT is for an emulator whose save folder was never there. One that is gone fails the run. */
enum class SkipReason { NOT_WATCHED, NOT_STARTED, NOT_SUPPORTED, NO_SAVE_ROOT, SYNCS_ITSELF, RUNNING, NEW_FOLDERS }
