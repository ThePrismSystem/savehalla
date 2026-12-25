package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class EmulatorProblemTest {
    private fun ran(
        outcome: BackupOutcome,
        fallback: String? = null,
    ) = SyncResult.Ran(outcome, emptyList(), fallback = fallback).problemOf("Azahar")

    @Test
    fun onlyAFullRunClearsTheProblem() {
        assertEquals(EmulatorProblem.Gone, ran(BackupOutcome.Done(0, 0)))
        assertEquals(EmulatorProblem.Unchanged, ran(BackupOutcome.Retry("RomM can't be reached")))
        assertEquals(EmulatorProblem.Unchanged, ran(BackupOutcome.SignedOut))
        assertEquals(EmulatorProblem.Noted("why"), ran(BackupOutcome.Done(0, 0), fallback = "why"))
    }

    @Test
    fun anEmulatorWithoutASaveRootHasAProblem() {
        val problem = assertIs<EmulatorProblem.Noted>(SyncResult.Skipped(SkipReason.NO_SAVE_ROOT).problemOf("Azahar"))
        assertEquals(
            "SaveHalla can't find where Azahar keeps its saves. Finish its setup and start a game in it once",
            problem.message,
        )
        assertEquals(EmulatorProblem.Gone, SyncResult.Skipped(SkipReason.SYNCS_ITSELF).problemOf("RetroArch"))
        assertEquals(EmulatorProblem.Unchanged, SyncResult.Skipped(SkipReason.RUNNING).problemOf("Azahar"))
    }
}
