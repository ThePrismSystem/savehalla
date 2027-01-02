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
    private val other = save(6, "other", "swanstation").copy(isShared = true)

    @Test
    fun aSaveOfADeviceThatHadTheOneHereCarriesOn() {
        val next = save(6, "next")
        assertTrue(SlotSaves(listOf(base, next)).carriesOn(next))
        assertTrue(SlotSaves(listOf(base, next)).carriesOn(next.copy(originDeviceId = "here")))
        val tablets = save(6, "next", from = "tablet")
        assertFalse(SlotSaves(listOf(base, tablets)).carriesOn(tablets))
    }

    @Test
    fun aSaveOfAnotherLayoutNeedsTheLabelToo() {
        assertTrue(SlotSaves(listOf(base), listOf(other)).carriesOn(other))
        val unlabelled = other.copy(isShared = false)
        assertFalse(SlotSaves(listOf(base), listOf(unlabelled)).carriesOn(unlabelled))
        val tablets = other.copy(originDeviceId = "tablet")
        assertFalse(SlotSaves(listOf(base), listOf(tablets)).carriesOn(tablets))
    }

    @Test
    fun aLineGoesOverSeveralDevices() {
        val last = save(7, "last", from = "tablet")
        val line = { step: RommSave, end: RommSave -> SlotSaves(listOf(base, end), listOf(step)).carriesOn(end) }
        assertTrue(line(other.copy(syncedBy = setOf("tablet")), last.copy(isShared = true)))
        // Each step from one layout to another needs the label.
        assertFalse(line(other.copy(syncedBy = setOf("tablet")), last))
        assertFalse(line(other.copy(syncedBy = setOf("tablet"), isShared = false), last.copy(isShared = true)))
        assertFalse(line(other, last.copy(isShared = true)))
    }

    @Test
    fun aRowWithoutAMakerIsNoStepOfALine() {
        val byHand = save(6, "by hand", from = null).copy(syncedBy = setOf("tablet"))
        val last = save(7, "last", from = "tablet")
        assertFalse(SlotSaves(listOf(base, byHand, last)).carriesOn(last))
        val phones = last.copy(originDeviceId = "phone")
        assertTrue(SlotSaves(listOf(base, byHand, phones)).carriesOn(phones))
    }

    @Test
    fun aTimeThatCantBeReadIsNeverLater() {
        assertTrue(base.isBefore(at(9)))
        listOf(null, "soon").forEach { assertFalse(base.isBefore(it)) }
        assertFalse(base.copy(updatedAt = "soon").isBefore(at(9)))
    }

    @Test
    fun withoutTheRowOrItsMakerTheLayoutTells() {
        val next = save(6, "next", from = "tablet")
        assertTrue(SlotSaves(listOf(next)).carriesOn(next))
        assertTrue(SlotSaves(listOf(next)).carriesOn(next, GameRecord(1, contentHash = "base")))
        assertTrue(SlotSaves(listOf(next)).carriesOn(next, GameRecord(1, layout = "duckstation")))
        assertFalse(SlotSaves(others = listOf(other)).carriesOn(other))
        val sentByHand = save(6, "next", from = null)
        assertTrue(SlotSaves(listOf(base, sentByHand)).carriesOn(sentByHand))
        val ofOther = other.copy(originDeviceId = null)
        assertFalse(SlotSaves(listOf(base), listOf(ofOther)).carriesOn(ofOther))
    }

    @Test
    fun aRowThatWasMovedUpDoesNotCarryOn() {
        listOf("phone", null).forEach { maker ->
            val old = save(4, "old", from = maker).copy(updatedAt = at(9))
            assertFalse(SlotSaves(listOf(base, old)).carriesOn(old))
        }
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
    fun theNewestRowWithAContentIsTheOne() {
        val slot = SlotSaves(listOf(save(1, "AB")), listOf(save(2, "ab"), save(3, "other").copy(contentHash = null)))
        assertEquals(2, slot.holding("ab")?.id)
        assertNull(slot.holding("none"))
        assertNull(SlotSaves().newest)
    }
}
