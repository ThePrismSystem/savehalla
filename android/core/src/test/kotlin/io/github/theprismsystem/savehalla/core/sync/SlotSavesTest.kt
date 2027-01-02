package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncedRow
import io.github.theprismsystem.savehalla.core.romm.RommSave
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlotSavesTest {
    private val family = setOf("duckstation", "swanstation", "armsx1")
    private val record = GameRecord(1, contentHash = "base", syncedSaveAt = at(5), syncedLayout = "duckstation")

    private fun at(minute: Int) = "2026-12-23T10:%02d:00".format(minute)

    private fun save(
        id: Int,
        hash: String,
        layout: String = "duckstation",
    ) = RommSave(id, "s.srm", "autosave", at(id), hash, 1, layout, "phone")

    private val base = save(5, "base")

    @Test
    fun aSaveThatRommHasNeedsNoUpload() {
        val needsNo = { slot: SlotSaves, of: GameRecord -> slot.needsNo(of, "swanstation", family) }
        assertTrue(needsNo(SlotSaves(others = listOf(base)), record))
        // It only ever was another emulator's, and that one has gone on.
        assertTrue(needsNo(SlotSaves(others = listOf(save(6, "next"))), record))
        assertTrue(needsNo(SlotSaves(others = listOf(save(6, "next"))), record.copy(syncedSaveAt = null)))
        assertFalse(needsNo(SlotSaves(others = listOf(save(4, "older"))), record))
        assertFalse(needsNo(SlotSaves(others = listOf(save(6, "next", "hakux"))), record))
        // Its own row is gone.
        assertFalse(needsNo(SlotSaves(others = listOf(save(6, "next"))), record.copy(syncedLayout = "swanstation")))
        assertFalse(needsNo(SlotSaves(others = listOf(save(6, "next"))), record.copy(syncedLayout = null)))
    }

    /** Beta.2 noted the content and the time, and RomM can have that content more than once by now. */
    @Test
    fun anOlderRecordFindsItsRow() {
        val twice = SlotSaves(listOf(save(3, "base"), base, save(7, "base")))
        assertEquals(5, twice.base(record)?.id)
        assertEquals(3, twice.base(record.copy(syncedSaveAt = "another"))?.id)
        assertNull(SlotSaves(listOf(save(6, "next"))).base(record))
        assertNull(twice.base(null))
    }

    @Test
    fun aRowWithTheSameIdIsAnotherOneWhenItsContentIs() {
        val known = record.copy(syncedRow = SyncedRow(5, "BASE"))
        assertEquals(5, SlotSaves(listOf(base)).base(known)?.id)
        assertNull(SlotSaves(listOf(save(5, "other"), save(6, "base"))).base(known))
    }

    @Test
    fun theNewestRowWithAContentIsTheOne() {
        val slot = SlotSaves(listOf(save(1, "AB")), listOf(save(2, "ab"), save(3, "other").copy(contentHash = null)))
        assertEquals(2, slot.holding("ab")?.id)
        assertNull(slot.holding("none"))
        assertNull(SlotSaves().newest)
    }
}
