package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import kotlin.test.Test
import kotlin.test.assertEquals

class ConflictsTest {
    private val save = Conflict("/g/gshe.iso", 1, "org.dolphinemu.dolphinemu")
    private val state = Conflict("/g/gshe.iso", 1, "org.dolphinemu.dolphinemu", slot = 2)
    private val records = SyncRecords(conflicts = mapOf(save.key to save, state.key to state))

    @Test
    fun keyOfAStateNamesItsSlot() {
        assertEquals("org.dolphinemu.dolphinemu:/g/gshe.iso", save.key)
        assertEquals("org.dolphinemu.dolphinemu:/g/gshe.iso#2", state.key)
    }

    @Test
    fun answerClearsTheConflictAndKeepsTheChoice() {
        val answered = Conflicts.answer(records, state.key, Choice.KEEP_ROMM)
        assertEquals(mapOf(save.key to save), answered.conflicts)
        assertEquals(mapOf(state.key to Choice.KEEP_ROMM), answered.answers)
    }

    @Test
    fun answerForAnUnknownConflictChangesNothing() {
        assertEquals(records, Conflicts.answer(records, "/g/other.iso", Choice.KEEP_DEVICE))
    }
}
