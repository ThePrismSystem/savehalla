package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.Played
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChangedAtTest {
    private val files = mapOf("a" to FileEntry("a", false, 1, 50), "b" to FileEntry("b", false, 1, 70))
    private val record = GameRecord(7)

    @Test
    fun aSaveWasPlayedWhenItsLastFileChanged() {
        assertEquals(Played(70, "Dolphin"), null.playedIn("Dolphin", files))
        assertEquals(Played(70, "Dolphin"), record.copy(pulledAtMs = 60).playedIn("Dolphin", files))
    }

    @Test
    fun aRestoreIsNoPlay() {
        assertNull(record.copy(pulledAtMs = 70).playedIn("Dolphin", files))
        assertNull(record.copy(putBackHere = true).playedIn("Dolphin", files))
        assertNull(record.playedIn("Dolphin", emptyMap()))
    }
}
