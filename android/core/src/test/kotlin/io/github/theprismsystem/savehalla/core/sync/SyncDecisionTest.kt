package io.github.theprismsystem.savehalla.core.sync

import kotlin.test.Test
import kotlin.test.assertEquals

class SyncDecisionTest {
    @Test
    fun sameOnBothSidesIsNothing() {
        assertEquals(SyncAction.NOTHING, SyncDecision.decide("a", "a", "x"))
    }

    @Test
    fun bothMissingIsNothing() {
        assertEquals(SyncAction.NOTHING, SyncDecision.decide(null, null, "x"))
    }

    @Test
    fun missingHereIsADownload() {
        assertEquals(SyncAction.DOWNLOAD, SyncDecision.decide(null, "r", "s"))
    }

    @Test
    fun missingInRommIsAnUpload() {
        assertEquals(SyncAction.UPLOAD, SyncDecision.decide("l", null, "s"))
    }

    @Test
    fun onlyRommChangedIsADownload() {
        assertEquals(SyncAction.DOWNLOAD, SyncDecision.decide("s", "r", "s"))
    }

    @Test
    fun onlyThisDeviceChangedIsAnUpload() {
        assertEquals(SyncAction.UPLOAD, SyncDecision.decide("l", "s", "s"))
    }

    @Test
    fun bothChangedIsAConflict() {
        assertEquals(SyncAction.CONFLICT, SyncDecision.decide("l", "r", "s"))
    }

    @Test
    fun neverSyncedAndDifferentIsAConflict() {
        assertEquals(SyncAction.CONFLICT, SyncDecision.decide("l", "r", null))
    }
}
