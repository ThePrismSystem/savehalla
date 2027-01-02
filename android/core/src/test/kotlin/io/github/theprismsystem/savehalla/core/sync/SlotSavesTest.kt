package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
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
        from: String? = "phone",
        had: Set<String> = emptySet(),
    ) = RommSave(id, "s.srm", "autosave", at(id), hash, 1, layout, from, syncedBy = had)

    private fun SlotSaves.carriesOn(
        next: RommSave,
        of: GameRecord = record,
    ) = carriesOn(next, of, "duckstation", "here")

    private val base = save(5, "base", had = setOf("phone"))

    @Test
    fun aSaveOfTheSameLayoutCarriesOn() {
        val next = save(6, "next", from = "tablet")
        assertTrue(SlotSaves(listOf(base, next)).carriesOn(next))
        // Without the row, the record tells the layout, and a record without one is this emulator's.
        assertTrue(SlotSaves(listOf(next)).carriesOn(next))
        assertTrue(SlotSaves(listOf(next)).carriesOn(next, GameRecord(1, contentHash = "base")))
        assertTrue(SlotSaves(listOf(next)).carriesOn(next, GameRecord(1, layout = "duckstation")))
    }

    @Test
    fun aSaveOfAnotherLayoutCarriesOnWhenItsDeviceHadTheOneHere() {
        val next = save(6, "next", "swanstation")
        assertTrue(SlotSaves(listOf(base, next)).carriesOn(next))
        assertTrue(SlotSaves(listOf(base, next)).carriesOn(next.copy(originDeviceId = "here")))
        assertFalse(SlotSaves(listOf(base, next)).carriesOn(next.copy(originDeviceId = "tablet")))
        assertFalse(SlotSaves(listOf(base, next)).carriesOn(next.copy(originDeviceId = null)))
        assertFalse(SlotSaves(listOf(base, next)).carriesOn(next.copy(isSeparate = true)))
        assertFalse(SlotSaves(listOf(next)).carriesOn(next))
    }

    @Test
    fun aRowThatWasMovedUpDoesNotCarryOn() {
        val old = save(4, "old").copy(updatedAt = at(9))
        assertFalse(SlotSaves(listOf(base, old)).carriesOn(old))
    }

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

    @Test
    fun theNewestUnseenSaveOfTheFamilyCounts() {
        val own = save(3, "own", "swanstation", from = "here", had = setOf("here", "phone"))
        val unseen = { slot: SlotSaves, of: GameRecord? -> slot.unseen(of, family, "here")?.id }
        val theirs = save(6, "theirs")
        assertEquals(7, unseen(SlotSaves(listOf(own), listOf(theirs, save(7, "later"))), null))
        assertEquals(6, unseen(SlotSaves(others = listOf(theirs)), null))
        assertEquals(6, unseen(SlotSaves(listOf(own), listOf(theirs.copy(originDeviceId = null))), null))
        val none =
            listOf(
                theirs.copy(emulator = "hakux"),
                theirs.copy(isSeparate = true),
                theirs.copy(originDeviceId = "here"),
                theirs.copy(syncedBy = setOf("here")),
                save(2, "older"),
            )
        none.forEach { assertNull(unseen(SlotSaves(listOf(own), listOf(it)), null), "$it") }
        // Its device never took a save of this emulator, which went over one of its before.
        val tablets = theirs.copy(originDeviceId = "tablet")
        val before = save(2, "before", from = "tablet")
        assertEquals(6, unseen(SlotSaves(listOf(own), listOf(tablets)), null))
        assertNull(unseen(SlotSaves(listOf(own), listOf(before, tablets)), null))
        val others = listOf(before.copy(emulator = "armsx1"), before.copy(originDeviceId = "phone"))
        others.forEach { assertEquals(6, unseen(SlotSaves(listOf(own), listOf(it, tablets)), null)) }
        assertEquals(6, unseen(SlotSaves(listOf(own), listOf(before.copy(updatedAt = at(4)), tablets)), null))
        // No later than the one last synced, which is another emulator's row.
        assertNull(unseen(SlotSaves(others = listOf(base, save(4, "older"))), record))
    }

    @Test
    fun theNewestRowWithAContentIsTheOne() {
        val slot = SlotSaves(listOf(save(1, "AB")), listOf(save(2, "ab"), save(3, "other").copy(contentHash = null)))
        assertEquals(2, slot.holding("ab")?.id)
        assertNull(slot.holding("none"))
        assertNull(SlotSaves().newest)
    }
}
