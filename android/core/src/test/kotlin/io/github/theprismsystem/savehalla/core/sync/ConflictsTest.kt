package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.Played
import io.github.theprismsystem.savehalla.core.romm.RommSave
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConflictsTest {
    private val save = Conflict("/g/gshe.iso", 1, "org.dolphinemu.dolphinemu")
    private val state =
        Conflict("/g/gshe.iso", 1, "org.dolphinemu.dolphinemu", slot = 2, statePath = "StateSaves/GSHE01.s02")
    private val records = SyncRecords(conflicts = mapOf(save.key to save, state.key to state))

    @Test
    fun rommsSideIsKnownOnceAListShowsIt() {
        // A refused upload knows nothing of what RomM has until the next list.
        val refused = Conflict("/g/gshe.iso", 7, "org.pkg")
        assertFalse(refused.rommSideKnown)
        val listed =
            refused.withRemote(
                RommSave(70, "a.gci", "autosave", "2026-12-22T10:00:00", "c0ffee", 7, null, null),
            )
        assertTrue(listed.rommSideKnown)
    }

    @Test
    fun keyOfAStateNamesItsSlot() {
        assertEquals("org.dolphinemu.dolphinemu:/g/gshe.iso", save.key.toString())
        assertEquals(
            ConflictKey(GameKey("org.dolphinemu.dolphinemu", "/g/gshe.iso"), "StateSaves/GSHE01.s02"),
            state.key,
        )
    }

    @Test
    fun answerClearsTheConflictAndKeepsTheChoice() {
        val answered = assertNotNull(Conflicts.answer(records, state, Choice.KEEP_ROMM))
        assertEquals(mapOf(save.key to save), answered.conflicts)
        assertEquals(mapOf(state.key to Answer(Choice.KEEP_ROMM)), answered.answers)
    }

    @Test
    fun answerHoldsOnlyForTheCopiesItWasGivenAbout() {
        val here = mapOf("a.gci" to FileEntry("a.gci", false, 8, 3))
        val played = mapOf("a.gci" to FileEntry("a.gci", false, 8, 9))
        val romms = Answer(Choice.KEEP_ROMM, here, 70, "monday")
        assertTrue(romms.holdsFor(here, 70, "monday"))
        assertFalse(romms.holdsFor(played, 70, "monday"))
        assertFalse(romms.holdsFor(here, 71, "tuesday"))
        assertFalse(romms.holdsFor(here, 70, "tuesday"))
        // Nothing in RomM to take.
        assertFalse(Answer(Choice.KEEP_ROMM, here).holdsFor(here, null, null))
    }

    @Test
    fun keepingThisDevicesSaveStillHoldsOnceThePlayerPlaysOn() {
        val here = mapOf("a.gci" to FileEntry("a.gci", false, 8, 3))
        val played = mapOf("a.gci" to FileEntry("a.gci", false, 8, 9))
        val mine = Answer(Choice.KEEP_DEVICE, here, 70, "monday")
        assertTrue(mine.holdsFor(played, 70, "monday"))
        assertFalse(mine.holdsFor(played, 71, "tuesday"))
        assertFalse(mine.holdsFor(emptyMap(), 70, "monday"))
        assertFalse(mine.holdsFor(played.mapValues { it.value.copy(size = 0) }, 70, "monday"))
        // The save couldn't be read.
        assertTrue(mine.copy(isUnread = true).holdsFor(here, 70, "monday"))
        assertFalse(mine.copy(isUnread = true).holdsFor(played, 70, "monday"))
    }

    @Test
    fun answerToAQuestionThatNoLongerWaitsIsNotTaken() {
        assertNull(Conflicts.answer(records, save.copy(path = "/g/other.iso"), Choice.KEEP_DEVICE))
    }

    @Test
    fun answerToAnOlderQuestionAboutTheSameGameIsNotTaken() {
        // A sync found a newer save in RomM while the player looked at the question about the one before.
        val asked = save.withRemote(70, "monday", "dev-2")
        val now = SyncRecords(conflicts = mapOf(save.key to save.withRemote(71, "tuesday", "dev-3")))
        assertNull(Conflicts.answer(now, asked, Choice.KEEP_DEVICE))
    }

    @Test
    fun aSaveInRommFromAnotherEmulatorHereTellsWhenItWasPlayed() {
        val played = mapOf("saves/a" to FileEntry("saves/a", false, 1, 500))
        val theirs = GameRecord(7, snapshot = played, uploadedAtMs = 9_000, syncedSaveAt = "t1")

        fun of(
            record: GameRecord,
            updatedAt: String? = "t1",
            pkg: String = "org.other",
        ) = Conflicts.playedHere(SyncRecords(mapOf(GameKey("org.peanuts", "/g") to record)), 7, updatedAt, pkg)
        assertEquals(PlayedHere("org.peanuts", 500), of(theirs))
        assertNull(of(theirs, pkg = "org.peanuts"))
        assertNull(of(theirs, updatedAt = "t2"))
        assertNull(of(theirs.copy(syncedSaveAt = null), updatedAt = null))
        assertNull(of(theirs.copy(romId = 8)))
        // Its files carry the time of the download.
        assertNull(of(theirs.copy(pulledAtMs = 9_500, uploadedAtMs = 9_000)))
        // Played and sent up again since.
        assertEquals(PlayedHere("org.peanuts", 500), of(theirs.copy(pulledAtMs = 9_500, uploadedAtMs = 9_900)))
        assertNull(of(theirs.copy(snapshot = emptyMap())))
    }

    @Test
    fun rommsSideSaysWhenAndInWhatItWasPlayed() {
        val conflict = Conflict("/g", 7, "org.a")
        val save =
            RommSave(3, "s.zip", "shared", "2026-12-31T00:00:00Z", null, 7, "l", "dev", played = Played(5, "Azahar"))
        assertEquals(5L to "Azahar", conflict.withRemote(save).let { it.remotePlayedAtMs to it.remoteEmulator })
        assertEquals(
            null to null,
            conflict.withRemote(save.copy(played = null)).let {
                it.remotePlayedAtMs to
                    it.remoteEmulator
            },
        )
    }
}
