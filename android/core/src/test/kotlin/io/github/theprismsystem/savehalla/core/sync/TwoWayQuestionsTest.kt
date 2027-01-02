package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.md5
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommState
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** When two-way sync asks the player, and when it must not. */
class TwoWayQuestionsTest : TwoWaySyncFixture() {
    private val state = "StateSaves/GSHE01.s01"
    private val stateKey = ConflictKey(GameKey(PKG, gshe.game.path), state)

    @Test
    fun olderSaveInAnotherFolderIsAskedAbout() {
        source.saves = listOf(remote("synced"))
        synced()
        sync()
        // The emulator now uses a folder with a save from long before.
        val other = File(dir, "other")
        File(other, gci(gshe)).also { it.parentFile.mkdirs() }.writeText("an old save")
        sync(from = other)
        assertEquals(emptyList(), uploads)
        assertNotNull(records.read().conflicts[saveKey])
    }

    @Test
    fun sameSaveInAnotherFolderIsNotAskedAbout() {
        source.saves = listOf(remote("synced"))
        synced()
        sync()
        val other = File(dir, "other")
        File(other, gci(gshe)).also { it.parentFile.mkdirs() }.writeText("my save")
        collected = CollectResult.Collected("save.gci", "synced", SaveChange.CHANGED, byteArrayOf(1))
        repeat(2) { sync(from = other) }
        assertEquals(emptyMap(), records.read().conflicts)
        // Once settled there, a change in the new folder goes up as before.
        File(other, gci(gshe)).writeText("played on in the new folder")
        collected = CollectResult.Collected("save.gci", "newer", SaveChange.CHANGED, byteArrayOf(1))
        assertEquals(BackupOutcome.Done(1, 0), sync(from = other).outcome)
    }

    @Test
    fun saveMadeAfterTheOldOneWasGoneIsAskedAbout() {
        source.saves = listOf(remote("synced"))
        synced()
        // The emulator's data was cleared, and it runs before RomM's save can come down.
        File(root, gci(gshe)).delete()
        running = setOf(PKG)
        sync()
        changeHere()
        running = emptySet()
        sync()
        assertEquals(emptyList(), uploads)
        assertNotNull(records.read().conflicts[saveKey])
    }

    @Test
    fun restoredSaveIsNoLongerCountedAsGone() {
        source.saves = listOf(remote("synced"))
        synced()
        File(root, gci(gshe)).delete()
        assertEquals(1, sync().pulled)
        changeHere()
        assertEquals(BackupOutcome.Done(1, 0), sync().outcome)
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun refusalOverAnotherEmulatorsSaveIsNoQuestion() {
        synced()
        changeHere()
        refusesStale = true
        source.saves = listOf(remote("synced"), remote("theirs", id = 90).copy(emulator = "retroarch_dolphin"))
        assertEquals(BackupOutcome.Done(1, 0), sync().outcome)
        assertTrue(uploads.single().overwrite)
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun refusalOverANewerSaveOfThisEmulatorIsAQuestion() {
        synced()
        changeHere()
        refusesStale = true
        source.saves = listOf(remote("synced"))
        // Another device uploads between the list and this device's upload.
        duringCollect = { source.saves += remote("theirs", id = 90).copy(updatedAt = "2026-12-23T12:00:00") }
        sync()
        assertEquals(emptyList(), uploads)
        assertEquals(90, records.read().conflicts[saveKey]?.remoteId)
    }

    @Test
    fun refusalWaitsAsAQuestionWhenRommWontListAgain() {
        synced()
        changeHere()
        refusesStale = true
        source.saves = listOf(remote("synced"))
        // The run lists once, and the look before the upload is the second time.
        source.duringListing = { if (source.listings == 2) source.fail = RommException.Http(500, "busy") }
        sync()
        assertEquals(emptyList(), uploads)
        assertEquals(70, records.read().conflicts[saveKey]?.remoteId)
    }

    @Test
    fun nothingGoesUpWhenRommCannotBeLookedAtRightBefore() {
        synced()
        changeHere()
        source.saves = listOf(remote("synced"))
        duringCollect = { source.fail = RommException.Http(500, "busy") }
        assertIs<BackupOutcome.Retry>(sync().outcome)
        assertEquals(emptyList(), uploads)
        assertEquals(emptyMap(), records.read().conflicts)
    }

    /** Two emulators with one layout sync for the first time, and both look at RomM before either sends. */
    @Test
    fun twoEmulatorsWithOneLayoutThatSyncAtOnceAsk() {
        val other = File(dir, "other")
        File(other, gci(gshe)).also { it.parentFile.mkdirs() }.writeText("ten minutes")
        settings.update { it.copy(watched = setOf(PKG, OTHER)) }
        duringCollect = { source.saves = listOf(remote("hundred hours").copy(originDeviceId = DEVICE)) }
        sync(other, OTHER)
        assertEquals(emptyList(), uploads)
        val question =
            records
                .read()
                .conflicts.values
                .single()
        assertEquals(OTHER to 70, question.pkg to question.remoteId)
        assertEquals(setOf(gci(gshe)), question.local.keys)
    }

    @Test
    fun aStateThatCameDuringTheRunIsAskedAbout() {
        write(state, "my state")
        synced()
        source.saves = listOf(remote("synced"))
        source.states = emptyList()
        changeHere()
        duringCollect = { source.states = listOf(stateInRomm(md5("their state"))) }
        sync()
        assertEquals(emptyList(), stateUploads)
        val question = assertNotNull(records.read().conflicts[stateKey])
        assertEquals(stateInRomm("").id to 1, question.remoteId to question.local.size)
    }

    @Test
    fun theSameStateThatCameDuringTheRunIsNoted() {
        write(state, "my state")
        synced()
        source.saves = listOf(remote("synced"))
        changeHere()
        duringCollect = { source.states = listOf(stateInRomm(md5("my state"))) }
        assertEquals(BackupOutcome.Done(1, 1), sync().outcome)
        assertEquals(emptyList(), stateUploads)
        assertNull(records.read().conflicts[stateKey])
        assertEquals(md5("my state"), record().states.getValue(state).version)
    }

    @Test
    fun sameStateOnBothSidesIsNoQuestion() {
        write(state, "my state")
        synced()
        source.saves = listOf(remote("synced"))
        source.states = listOf(stateInRomm(md5("my state")))
        sync()
        assertNull(records.read().conflicts[stateKey])
        assertEquals(emptyList(), stateUploads)
        // It counts as synced, so a newer one in RomM comes down.
        source.states = listOf(stateInRomm("newer", "2026-12-24T10:00:00").copy(contentHash = null))
        assertEquals(1, sync().pulled)
    }

    @Test
    fun differentStatesAreStillAQuestion() {
        write(state, "my state")
        synced()
        source.saves = listOf(remote("synced"))
        source.states = listOf(stateInRomm(md5("their state")))
        sync()
        assertNotNull(records.read().conflicts[stateKey])
    }

    @Test
    fun statesWaitWhileRommWontListThem() {
        synced()
        changeHere()
        write(state, "my state")
        source.fail = RommException.Http(422, "rom_ids")
        val result = sync()
        assertEquals(1, uploads.size)
        assertEquals(emptyList(), stateUploads)
        assertTrue("save states wait" in result.fallback.orEmpty(), result.fallback)
    }

    private fun stateInRomm(
        hash: String,
        at: String = "2026-12-23T10:00:00",
    ) = RommState(7, "GSHE01.s01", at, 1, hash, LAYOUT, "dev-2")
}
