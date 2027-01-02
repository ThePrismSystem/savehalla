package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import kotlin.test.Test
import kotlin.test.assertEquals

class EmulatorProblemTest {
    private fun ran(
        outcome: BackupOutcome,
        fallback: String? = null,
    ) = SyncResult.Ran(outcome, emptyList(), fallback = fallback).problemOf()

    @Test
    fun onlyAFullRunClearsTheProblem() {
        assertEquals(EmulatorProblem.Gone, ran(BackupOutcome.Done(0, 0)))
        assertEquals(EmulatorProblem.Unchanged, ran(BackupOutcome.Retry("RomM can't be reached")))
        assertEquals(EmulatorProblem.Unchanged, ran(BackupOutcome.SignedOut))
        assertEquals(EmulatorProblem.Noted("why"), ran(BackupOutcome.Done(0, 0), fallback = "why"))
    }

    /** A note such as that a card slot isn't backed up would pass for why RomM is out of reach. */
    @Test
    fun aNoteIsNotWhyARunStopped() {
        listOf(BackupOutcome.Retry("down"), BackupOutcome.SignedOut, BackupOutcome.NeedsProfile(listOf("a"))).forEach {
            assertEquals(EmulatorProblem.Unchanged, ran(it, "Slot B isn't backed up."))
        }
    }

    @Test
    fun anEmulatorThatWasNeverSetUpHasNoProblem() {
        assertEquals(EmulatorProblem.Gone, SyncResult.Skipped(SkipReason.NO_SAVE_ROOT).problemOf())
        assertEquals(EmulatorProblem.Gone, SyncResult.Skipped(SkipReason.SYNCS_ITSELF).problemOf())
        assertEquals(EmulatorProblem.Unchanged, SyncResult.Skipped(SkipReason.RUNNING).problemOf())
    }

    @Test
    fun whatEachGroupSaysIsToldOnce() {
        val said = listOf("One.", null, "Two.", "One.")
        val runs = said.map { SyncResult.Ran(BackupOutcome.Done(1, 0), emptyList(), fallback = it) }
        assertEquals("One. Two.", SyncResult.merge(runs, emptyList()).fallback)
        assertEquals(null, SyncResult.merge(runs.filter { it.fallback == null }, emptyList()).fallback)
    }
}
