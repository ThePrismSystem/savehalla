package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameDetailsTest {
    private fun file(
        path: String,
        atMs: Long,
    ) = path to FileEntry(path, false, 1, atMs)

    private val antz = "states/mGBA/Antz.state"
    private val state = StateRecord(0, "sha", "v1", "/storage/emulated/0/RetroArch/states/mGBA", rommAtMs = 700)
    private val stateOnly = GameRecord(1, snapshot = mapOf(file(antz, 500)), states = mapOf(antz to state))

    private fun remoteState(
        version: String,
        at: String,
        emulator: String = "mgba",
    ) = RommState(1, "Antz.state", at, 1, version, emulator, null)

    @Test
    fun aStateWithoutASaveShowsOnBothSides() {
        val details = GameDetails.of(stateOnly, null)
        assertEquals(SaveTimes(null, 500, 0), details.device)
        assertEquals(SaveTimes(null, 700, 0), details.romm)
        assertEquals(700L, details.lastSyncMs)
        assertFalse(details.cameDown)
        assertEquals(listOf("Internal storage/RetroArch/states/mGBA/Antz.state"), details.statePlaces)
        assertTrue(details.synced)
    }

    /** Older versions didn't note when a state went up. */
    @Test
    fun aStateNotedBeforeTakesRommsTime() {
        val old = stateOnly.copy(states = mapOf(antz to state.copy(rommAtMs = null, folder = null)))
        assertEquals(500L, GameDetails.of(old, null).romm.stateAtMs)
        val copies = RommCopies.of(emptyList(), listOf(remoteState("v1", "1970-01-01T00:00:02Z")), "mgba")
        assertEquals(2_000L, GameDetails.of(old, copies).romm.stateAtMs)
        assertEquals(0, GameDetails.of(old, copies).kept)
        val unversioned = stateOnly.copy(states = mapOf(antz to StateRecord(1, "sha")))
        assertEquals(SaveTimes(null, 500, 1), GameDetails.of(unversioned, null).romm)
        // Nothing tells which slot this one of RomM's is.
        assertEquals(SaveTimes(null, 2_000), GameDetails.of(unversioned, copies).romm)
        assertNull(GameDetails.of(unversioned, copies).lastSyncMs)
    }

    @Test
    fun saveAndStateHaveTheirOwnTimes() {
        val record =
            stateOnly.copy(
                snapshot = stateOnly.snapshot + file("saves/mGBA/Antz.srm", 300),
                contentHash = "h",
                uploadedAtMs = 400,
                pulledAtMs = 900,
                slot = "AYN Thor",
                emulatorVersion = "1.21",
                savePlaces = listOf("/storage/6B10-F074/saves/Antz.srm"),
            )
        val details = GameDetails.of(record, null)
        assertEquals(SaveTimes(300, 500, 0), details.device)
        assertEquals(900L, details.romm.saveAtMs)
        assertEquals(900L to true, details.lastSyncMs to details.cameDown)
        assertEquals(listOf("SD card/saves/Antz.srm"), details.savePlaces)
        assertEquals("AYN Thor" to "1.21", details.slot to details.emulatorVersion)
        val folders = record.copy(savePlaces = emptyList(), saveFolders = setOf("/data/data/a"))
        assertEquals(listOf("/data/data/a"), GameDetails.of(folders, null).savePlaces)
    }

    @Test
    fun aCopiedSaveHasTheTimeRommGotIt() {
        val save = RommSave(2, "s", "autosave", "1970-01-01T00:00:05Z", "h", 1, "mgba", null)
        val copies = RommCopies.of(listOf(save), emptyList(), "mgba")
        val copied = stateOnly.copy(syncedSaveAt = "1970-01-01T00:00:08Z")
        assertEquals(8_000L, GameDetails.of(copied, copies).romm.saveAtMs)
        assertEquals(5_000L, GameDetails.of(copied.copy(syncedSaveAt = "now"), copies).romm.saveAtMs)
    }

    @Test
    fun aGameThatNeverSyncedShowsWhatRommHas() {
        val save = RommSave(2, "s", "autosave", "1970-01-01T00:00:05Z", "h", 1, "mgba", null)
        val states = listOf(remoteState("a", "1970-01-01T00:00:03Z"), remoteState("b", "1970-01-01T00:00:09Z", "other"))
        val details = GameDetails.of(null, RommCopies.of(listOf(save), states, "mgba"))
        assertEquals(SaveTimes(5_000, 3_000), details.romm)
        assertEquals(1, details.kept)
        assertFalse(details.synced)
        assertEquals(9_000L, RommCopies.of(emptyList(), states, null).stateTimes["b"])
        assertEquals(GameDetails(), GameDetails.of(null, null))
    }

    @Test
    fun timesRommWritesAnotherWayAreLeftOut() {
        val save = RommSave(2, "s", "autosave", "now", "h", 1, "mgba", null)
        val copies = RommCopies.of(listOf(save), listOf(remoteState("a", "now")), "mgba")
        assertEquals(RommCopies(1, null), copies)
        assertEquals(GameDetails(kept = 1), GameDetails.of(null, copies))
    }

    @Test
    fun theNewestOfSeveralStatesShows() {
        val second = "states/mGBA/Antz.state2"
        val gone = "states/mGBA/Antz.state3"
        val record =
            stateOnly.copy(
                snapshot = stateOnly.snapshot + file(second, 900),
                states =
                    stateOnly.states + (second to state.copy(slot = 2, version = "v2", rommAtMs = 950)) +
                        (gone to StateRecord(3, "sha")),
            )
        val details = GameDetails.of(record, null)
        assertEquals(SaveTimes(null, 900, 2) to SaveTimes(null, 950, 2), details.device to details.romm)
        assertEquals(2, details.statePlaces.size)
        assertEquals(SaveTimes(), GameDetails.of(GameRecord(1), null).device)
    }

    @Test
    fun aNewerStateOfAnotherDeviceIsRommsLatest() {
        val states = listOf(remoteState("v1", "1970-01-01T00:00:01Z"), remoteState("v9", "1970-01-01T00:00:08Z"))
        val copies = RommCopies.of(emptyList(), states, "mgba")
        assertEquals(SaveTimes(null, 8_000), GameDetails.of(stateOnly, copies).romm)
        assertEquals(SaveTimes(null, 8_000), GameDetails.of(GameRecord(1), copies).romm)
    }

    /** A state that came down moves the record's time, not that of the save. */
    @Test
    fun rommsOwnTimeOfTheSaveCounts() {
        val record = stateOnly.copy(contentHash = "h", uploadedAtMs = 400, pulledAtMs = 900)
        assertEquals(400L, GameDetails.of(record, RommCopies(1, 400)).romm.saveAtMs)
    }
}
