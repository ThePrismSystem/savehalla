package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommState
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TwoWaySyncTest : TwoWaySyncFixture() {
    @Test
    fun twoPackagesOfOneGameKeepTheirOwnRecords() {
        val other = File(dir, "other")
        File(other, gci(gshe)).also { it.parentFile.mkdirs() }.writeText("the other emulator's save")
        synced()
        synced(from = other, pkg = OTHER)
        source.saves = listOf(remote("synced"))
        repeat(2) {
            assertEquals(BackupOutcome.Done(0, 0), sync().outcome)
            assertEquals(BackupOutcome.Done(0, 0), sync(other, OTHER).outcome)
        }
        assertEquals(emptyList(), uploads)
        assertEquals(emptyList(), restores)
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun pullsANewerSaveForAClosedEmulator() {
        synced()
        source.saves = listOf(remote("theirs"))
        val result = sync()
        assertEquals(1, result.pulled)
        assertEquals(BackupOutcome.Done(0, 0), result.outcome)
        assertEquals("restored save", File(root, gci(gshe)).readText())
        assertEquals("theirs", record().contentHash)
        assertEquals(File(root, gci(gshe)).length(), record().snapshot[gci(gshe)]?.size)
        assertEquals(emptyList(), uploads)
        assertEquals(false, restores.single().overwriteLocal)
    }

    @Test
    fun changeAfterAPullUploads() {
        synced()
        source.saves = listOf(remote("theirs"))
        sync()
        changeHere()
        assertEquals(BackupOutcome.Done(1, 0), sync().outcome)
        assertEquals("autosave", uploads.single().slot)
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun uploadsALocalChangeToAutosave() {
        synced()
        changeHere()
        source.saves = listOf(remote("synced"))
        assertEquals(BackupOutcome.Done(1, 0), sync().outcome)
        assertEquals("autosave", uploads.single().slot)
        assertEquals(false, uploads.single().overwrite)
        assertEquals(emptyList(), restores)
    }

    @Test
    fun bothChangedNeedsAnAnswer() {
        synced()
        changeHere()
        source.saves = listOf(remote("theirs"))
        sync()
        assertEquals(emptyList(), uploads)
        assertEquals(emptyList(), restores)
        val conflict = assertNotNull(records.read().conflicts[saveKey])
        assertEquals(
            Conflict(
                gshe.game.path,
                1,
                PKG,
                null,
                70,
                "2026-12-23T10:00:00",
                "dev-2",
                File(root, gci(gshe)).lastModified(),
                remoteDeviceName = "Odin",
                local = conflict.local,
            ),
            conflict,
        )
        assertEquals(setOf(gci(gshe)), conflict.local.keys)
    }

    @Test
    fun uploadRefusedWith409NeedsAnAnswer() {
        synced()
        changeHere()
        source.saves = listOf(remote("synced"))
        refuseUpload = RommException.Conflict("moved on")
        sync()
        val conflict = assertNotNull(records.read().conflicts[saveKey])
        assertEquals(
            Triple(70, "2026-12-23T10:00:00", "dev-2"),
            Triple(conflict.remoteId, conflict.remoteUpdatedAt, conflict.remoteDevice),
        )
        assertEquals("Odin", conflict.remoteDeviceName)
        assertNull(record().problem)
    }

    @Test
    fun keepRommsPullsOverTheDevice() {
        synced()
        changeHere()
        source.saves = listOf(remote("theirs"))
        sync()
        give(Choice.KEEP_ROMM)
        assertEquals(1, sync().pulled)
        assertEquals(true, restores.single().overwriteLocal)
        assertEquals(emptyMap(), records.read().answers)
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals(emptyList(), uploads)
    }

    /** Both sides changed the save, and the player answered [choice]. */
    private fun answered(choice: Choice) {
        synced()
        changeHere()
        source.saves = listOf(remote("theirs"))
        sync()
        give(choice)
    }

    @Test
    fun failedPullKeepsTheAnswer() {
        answered(Choice.KEEP_ROMM)
        source.downloadFail = RommException.Http(404, "gone")
        assertEquals(0, sync().pulled)
        // Used up, the player would be asked again with no word of why their choice didn't stick.
        assertEquals(Choice.KEEP_ROMM, records.read().answers[saveKey]?.choice)
        assertTrue("404" in record().problem.orEmpty())
    }

    @Test
    fun retryMidPullKeepsTheAnswers() {
        answered(Choice.KEEP_ROMM)
        source.downloadFail = RommException.Unreachable(IOException("down"))
        assertIs<BackupOutcome.Retry>(sync().outcome)
        assertEquals(Choice.KEEP_ROMM, records.read().answers[saveKey]?.choice)
    }

    @Test
    fun answerWhosePullCameDownIsUsedUpWhenTheRestWaits() {
        answered(Choice.KEEP_ROMM)
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        // The player starts the game once its save is down, before the state comes.
        afterRestore = { running = setOf(PKG) }
        val result = sync()
        assertEquals(1, result.pulled)
        assertEquals(listOf(gshe.game.path), result.deferred)
        // Kept, the answer would pull RomM's save again over what the player saves in this session.
        assertNull(records.read().answers[saveKey])
    }

    @Test
    fun answerWhosePullCameDownIsUsedUpWhenALaterPullRetries() {
        answered(Choice.KEEP_ROMM)
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        source.stateDownloadFail = RommException.Unreachable(IOException("down"))
        assertIs<BackupOutcome.Retry>(sync().outcome)
        assertNull(records.read().answers[saveKey])
    }

    @Test
    fun runningEmulatorKeepsItsAnswer() {
        answered(Choice.KEEP_ROMM)
        running = setOf(PKG)
        assertEquals(listOf(gshe.game.path), sync().deferred)
        assertEquals(Choice.KEEP_ROMM, records.read().answers[saveKey]?.choice)
    }

    @Test
    fun helperGoneMidPullRetriesTheRun() {
        answered(Choice.KEEP_ROMM)
        pullAccess =
            object : SaveRootAccess by access {
                override suspend fun copy(
                    path: String,
                    into: File,
                ): Unit = throw HelperGone()

                override suspend fun write(
                    path: String,
                    from: File,
                ): Unit = throw HelperGone()
            }
        assertEquals(gshe.game.path, assertIs<BackupOutcome.Retry>(sync().outcome).game)
        // Not the game's fault: nothing is noted against it, and the answer waits for the retry.
        assertNull(record().problem)
        assertEquals(Choice.KEEP_ROMM, records.read().answers[saveKey]?.choice)
    }

    @Test
    fun stateAnswerKeepRommPullsTheState() {
        synced()
        write("StateSaves/GSHE01.s01", "my state")
        source.saves = listOf(remote("synced"))
        sync()
        write("StateSaves/GSHE01.s01", "my newer state")
        source.states = listOf(RommState(7, "GSHE01.s01", "2026-12-23T11:00:00", 1, fakeStateHash(7), LAYOUT, "dev-2"))
        sync()
        val key = ConflictKey(GameKey(PKG, gshe.game.path), "StateSaves/GSHE01.s01")
        give(Choice.KEEP_ROMM, key)
        assertEquals(1, sync().pulled)
        assertEquals("state 7", File(root, "StateSaves/GSHE01.s01").readText())
        assertNull(records.read().answers[key])
        assertNull(records.read().conflicts[key])
    }

    @Test
    fun keepDevicesUploadsWithOverwrite() {
        synced()
        changeHere()
        source.saves = listOf(remote("theirs"))
        sync()
        give(Choice.KEEP_DEVICE)
        sync()
        assertEquals(true, uploads.single().overwrite)
        assertEquals(emptyList(), restores)
        assertEquals(emptyMap(), records.read().answers)
    }

    @Test
    fun unchangedSaveMissingFromRommIsUploaded() {
        synced(hash = "local-hash", slot = "Thor")
        collected =
            CollectResult.Collected("save.gci", "local-hash", SaveChange.UNCHANGED, byteArrayOf(1))
        assertEquals(BackupOutcome.Done(1, 0), sync().outcome)
        assertEquals("autosave", uploads.single().slot)
    }

    @Test
    fun runningEmulatorWaitsForItsPull() {
        synced()
        running = setOf(PKG)
        source.saves = listOf(remote("theirs"))
        val result = sync()
        assertEquals(listOf(gshe.game.path), result.deferred)
        assertEquals(0, result.pulled)
        assertEquals("my save", File(root, gci(gshe)).readText())
    }

    @Test
    fun statesGoBothWays() {
        synced()
        write("StateSaves/GSHE01.s01", "my state")
        source.saves = listOf(remote("synced"))
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        val result = sync()
        assertEquals("GSHE01.s01", stateUploads.single().fileName)
        assertEquals("state 6", File(root, "StateSaves/GSHE01.s02").readText())
        assertEquals(1, result.pulled)
        assertEquals(
            mapOf(1 to "romm-GSHE01.s01", 2 to fakeStateHash(6)),
            record().states.values.associate { it.slot to it.version },
        )
    }

    @Test
    fun statePullLeavesAChangedSaveToUpload() {
        synced()
        changeHere()
        // A proxy refuses the save, while a state from another device comes down in the same run.
        refuseUpload = RommException.Http(413, "too large")
        source.saves = listOf(remote("synced"))
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        assertEquals(1, sync().pulled)
        assertEquals(emptyList(), uploads)
        refuseUpload = null
        sync()
        assertEquals("autosave", uploads.single().slot)
    }

    @Test
    fun emulatorStartedDuringPullsDefersTheRest() {
        synced()
        source.saves = listOf(remote("theirs"))
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        // The player starts the emulator while its save comes down.
        afterRestore = { running = setOf(PKG) }
        val result = sync()
        assertEquals(1, result.pulled)
        assertEquals(listOf(gshe.game.path), result.deferred)
        assertFalse(File(root, "StateSaves/GSHE01.s02").exists())
    }

    @Test
    fun backupAfterARestoreKeepsTheRestoresState() {
        synced()
        changeHere()
        source.saves = listOf(remote("synced"))
        // A launch pull restores the same save while this backup collects it.
        duringCollect = {
            duringCollect = {}
            val pass = PullPass(EmulatorRun(PKG, dolphin, root.path, emptyList(), emptyMap()), access) { true }
            runBlocking { puller.pullSave(pass, gshe, remote("theirs"), SaveFiles(listOf(gci(gshe))), true) }
        }
        sync()
        // sigil's base for the save is the restore's: the backup collected from the save before it.
        assertEquals(
            listOf(Base64.getEncoder().encodeToString(byteArrayOf(2))),
            records
                .read()
                .sigilState.values
                .toList(),
        )
    }

    @Test
    fun stateChangedOnBothSidesNeedsAnAnswer() {
        synced()
        write("StateSaves/GSHE01.s01", "my state")
        source.saves = listOf(remote("synced"))
        sync()
        write("StateSaves/GSHE01.s01", "my newer state")
        source.states = listOf(RommState(7, "GSHE01.s01", "2026-12-23T11:00:00", 1, fakeStateHash(7), LAYOUT, "dev-2"))
        sync()
        val conflict =
            assertNotNull(records.read().conflicts[ConflictKey(GameKey(PKG, gshe.game.path), "StateSaves/GSHE01.s01")])
        assertEquals(7, conflict.remoteId)
        assertEquals("dev-2", conflict.remoteDevice)
        assertEquals("my newer state", File(root, "StateSaves/GSHE01.s01").readText())
        assertEquals(1, stateUploads.size)
    }

    @Test
    fun failedUploadPullsNothing() {
        synced()
        changeHere()
        refuseUpload = RommException.Unreachable(IOException("down"))
        source.saves = listOf(remote("synced"))
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        val result = sync()
        assertIs<BackupOutcome.Retry>(result.outcome)
        assertEquals(0, result.pulled)
        assertFalse(File(root, "StateSaves/GSHE01.s02").exists())
    }

    @Test
    fun signedOutDuringAPullStopsTheRun() {
        synced()
        source.saves = listOf(remote("theirs"))
        source.downloadFail = RommException.Unauthorized()
        assertEquals(BackupOutcome.SignedOut, sync().outcome)
        assertEquals("my save", File(root, gci(gshe)).readText())
    }

    @Test
    fun unreachableDuringAPullAsksForRetry() {
        synced()
        source.saves = listOf(remote("theirs"))
        source.downloadFail = RommException.Unreachable(IOException("down"))
        assertEquals(gshe.game.path, assertIs<BackupOutcome.Retry>(sync().outcome).game)
        assertEquals("my save", File(root, gci(gshe)).readText())
    }

    @Test
    fun failedPullKeepsTheSaveAndNotesTheError() {
        synced()
        source.saves = listOf(remote("theirs"))
        source.downloadFail = RommException.Http(404, "gone")
        val result = sync()
        assertEquals(BackupOutcome.Done(0, 0), result.outcome)
        assertEquals(0, result.pulled)
        assertEquals("my save", File(root, gci(gshe)).readText())
        assertNotNull(record().problem)
    }

    @Test
    fun rommRefusalFallsBackToBackupOnly() {
        synced()
        changeHere()
        // RomM answers, but won't list: a retry would get the same answer, and nothing would go up meanwhile.
        source.fail = RommException.Http(422, "rom_ids")
        val result = sync()
        assertEquals(BackupOutcome.Done(1, 0), result.outcome)
        assertEquals("autosave", uploads.single().slot)
        assertEquals(false, uploads.single().overwrite)
        assertTrue("422" in assertNotNull(result.fallback))
        assertEquals(emptyList(), restores)
    }

    @Test
    fun aFallbackLeavesAnOldSaveOfAnotherFolderAlone() {
        synced()
        // The save changes a minute from now, in the fixture.
        val later = System.currentTimeMillis() + 3_600_000
        records.update { all ->
            all.copy(games = all.games.mapValues { it.value.copy(saveFolders = setOf("/card"), pulledAtMs = later) })
        }
        changeHere()
        source.fail = RommException.Http(422, "rom_ids")
        assertEquals(BackupOutcome.Done(0, 0), sync().outcome)
        assertEquals(emptyList(), uploads)
    }

    @Test
    fun listingFailureAsksForRetry() {
        synced()
        changeHere()
        source.fail = RommException.Unreachable(IOException("down"))
        assertIs<BackupOutcome.Retry>(sync().outcome)
        assertEquals(emptyList(), uploads)
        source.fail = RommException.Unauthorized()
        assertEquals(BackupOutcome.SignedOut, sync().outcome)
    }

    @Test
    fun staleConflictsGoAndOtherEmulatorsStay() {
        synced()
        val other = Conflict("/g/other.iso", 2, "dev.eden.eden_emulator")
        records.update { it.copy(conflicts = mapOf(other.key to other)) }
        records.update { it.copy(conflicts = it.conflicts + (saveKey to Conflict(gshe.game.path, 1, PKG))) }
        source.saves = listOf(remote("synced"))
        sync()
        assertEquals(mapOf(other.key to other), records.read().conflicts)
    }

    @Test
    fun sigilConflictOnPullNeedsAnAnswer() {
        synced()
        source.saves = listOf(remote("theirs"))
        restoreResult = RestoreResult.Conflict
        assertEquals(0, sync().pulled)
        assertTrue(saveKey in records.read().conflicts)
    }

    @Test
    fun answerForRommsSaveIsDroppedOnceThePlayerPlaysOn() {
        answered(Choice.KEEP_ROMM)
        running = setOf(PKG)
        sync()
        // The pull waited for the emulator to close, and the player saved again before it did.
        File(root, gci(gshe)).writeText("an hour later")
        running = emptySet()
        assertEquals(0, sync().pulled)
        assertEquals("an hour later", File(root, gci(gshe)).readText())
        assertNull(records.read().answers[saveKey])
        assertTrue(saveKey in records.read().conflicts)
    }

    @Test
    fun answerForThisDevicesSaveIsUsedUpByItsUpload() {
        answered(Choice.KEEP_DEVICE)
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        source.stateDownloadFail = RommException.Unreachable(IOException("down"))
        assertIs<BackupOutcome.Retry>(sync().outcome)
        assertEquals(true, uploads.single().overwrite)
        // Kept, it would put this save over whatever another device uploads before the next run.
        assertNull(records.read().answers[saveKey])
    }

    @Test
    fun answerForThisDevicesSaveIsAskedAgainOnceRommHasANewerOne() {
        answered(Choice.KEEP_DEVICE)
        source.saves = listOf(remote("another device's later save", id = 71))
        sync()
        assertEquals(emptyList(), uploads)
        assertNull(records.read().answers[saveKey])
        assertEquals(71, records.read().conflicts[saveKey]?.remoteId)
    }

    @Test
    fun emulatorStartedDuringADownloadIsNotWrittenUnder() {
        synced()
        source.saves = listOf(remote("theirs"))
        source.duringDownload = { running = setOf(PKG) }
        val result = sync()
        assertEquals(listOf(gshe.game.path), result.deferred)
        assertEquals(0, result.pulled)
        assertEquals(emptyList(), restores)
        assertEquals("my save", File(root, gci(gshe)).readText())
    }

    /** The emulator started after the restore's last write, and saved before its files were noted. */
    @Test
    fun saveMadeBeforeThePulledFilesAreNotedIsUploadedNext() {
        synced()
        source.saves = listOf(remote("theirs"))
        afterRestore = {
            changeHere()
            running = setOf(PKG)
        }
        assertEquals(1, sync().pulled)
        running = emptySet()
        afterRestore = {}
        sync()
        assertEquals("local-hash", uploads.single().contentHash)
        assertEquals("my newer save", File(root, gci(gshe)).readText())
    }

    /** The question is about the save as it is once the download is there, so the first answer to it holds. */
    @Test
    fun anAnswerAboutASaveThatChangedDuringThePullHolds() {
        synced()
        source.saves = listOf(remote("theirs"))
        source.duringDownload = ::changeHere
        assertEquals(0, sync().pulled)
        source.duringDownload = {}
        val asked = records.read().conflicts.getValue(saveKey)
        assertEquals(File(root, gci(gshe)).lastModified(), asked.localChangedAtMs)
        give(Choice.KEEP_ROMM)
        assertEquals(1, sync().pulled)
        assertEquals("restored save", File(root, gci(gshe)).readText())
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun anAnswerAboutAStateThatChangedDuringThePullHolds() {
        synced()
        write("StateSaves/GSHE01.s01", "my state")
        source.saves = listOf(remote("synced"))
        sync()
        source.states = listOf(RommState(7, "GSHE01.s01", "2026-12-23T11:00:00", 1, fakeStateHash(7), LAYOUT, "dev-2"))
        source.duringStateDownload = { write("StateSaves/GSHE01.s01", "made meanwhile") }
        sync()
        source.duringStateDownload = {}
        give(Choice.KEEP_ROMM, ConflictKey(GameKey(PKG, gshe.game.path), "StateSaves/GSHE01.s01"))
        assertEquals(1, sync().pulled)
        assertEquals("state 7", File(root, "StateSaves/GSHE01.s01").readText())
    }

    @Test
    fun saveMadeWhileTheRestComesDownIsUploadedNext() {
        synced()
        source.saves = listOf(remote("theirs"))
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, fakeStateHash(6), LAYOUT, "dev-2"))
        source.duringStateDownload = { changeHere() }
        sync()
        sync()
        assertEquals("autosave", uploads.single().slot)
    }

    @Test
    fun stateMadeDuringTheRunIsNotReplaced() {
        synced()
        write("StateSaves/GSHE01.s01", "my state")
        source.saves = listOf(remote("synced"))
        sync()
        source.states = listOf(RommState(7, "GSHE01.s01", "2026-12-23T11:00:00", 1, fakeStateHash(7), LAYOUT, "dev-2"))
        source.duringStateDownload = { write("StateSaves/GSHE01.s01", "made meanwhile") }
        assertEquals(0, sync().pulled)
        assertEquals("made meanwhile", File(root, "StateSaves/GSHE01.s01").readText())
        assertTrue(ConflictKey(GameKey(PKG, gshe.game.path), "StateSaves/GSHE01.s01") in records.read().conflicts)
    }

    @Test
    fun saveOlderThanTheOneLastSyncedNeedsAnAnswer() {
        synced()
        source.saves = listOf(remote("theirs"))
        sync()
        // RomM's server went back to last night's backup, or its newest save was deleted.
        source.saves = listOf(remote("last night's", id = 60).copy(updatedAt = "2026-12-22T10:00:00"))
        assertEquals(0, sync().pulled)
        assertEquals(60, records.read().conflicts[saveKey]?.remoteId)
    }

    /** Settings restored after a reset say when the game last synced, not what its save held. */
    @Test
    fun aRestoredHistoryAsksAboutASaveThatDiffers() {
        records.write(SyncRecords(mapOf(GameKey(PKG, gshe.game.path) to GameRecord(1, uploadedAtMs = 5, pkg = PKG))))
        source.saves = listOf(remote("theirs"))
        assertEquals(0, sync().pulled)
        assertTrue(saveKey in records.read().conflicts)
        assertEquals(emptyList(), uploads)
        assertEquals(emptyList(), restores)
    }

    @Test
    fun identicalSavesWithNoRecordAreNoConflict() {
        source.saves = listOf(remote("local-hash"))
        sync()
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals(emptyList(), uploads)
        assertEquals("local-hash", record().contentHash)
        changeHere()
        collected = CollectResult.Collected("save.gci", "newer-hash", SaveChange.CHANGED, byteArrayOf(1))
        assertEquals(BackupOutcome.Done(1, 0), sync().outcome)
    }

    @Test
    fun stateListedWithoutAHashComesDownOnce() {
        synced()
        source.saves = listOf(remote("synced"))
        source.states = listOf(RommState(6, "GSHE01.s02", "2026-12-23T10:00:00", 1, null, LAYOUT, "dev-2"))
        assertEquals(1, sync().pulled)
        assertEquals(0, sync().pulled)
        source.states = source.states.map { it.copy(updatedAt = "2026-12-23T12:00:00") }
        assertEquals(1, sync().pulled)
    }

    /** A core that closes after the restore writes the save it held back over it. */
    @Test
    fun aRestoreThatCameUndoneIsDoneAgain() {
        synced()
        changeHere()
        collected = CollectResult.Collected("save.gci", "old", SaveChange.RESTORE_UNDONE, byteArrayOf(1))
        source.saves = listOf(remote("synced"))
        val result = sync()
        assertEquals(1, result.pulled)
        assertEquals(emptyList(), uploads)
        assertTrue(restores.single().overwriteLocal)
        assertEquals("restored save", File(root, gci(gshe)).readText())
    }

    @Test
    fun aRestoreThatCameUndoneGoesUpWhenRommLostItsSave() {
        synced()
        changeHere()
        collected = CollectResult.Collected("save.gci", "old", SaveChange.RESTORE_UNDONE, byteArrayOf(1))
        assertEquals(BackupOutcome.Done(1, 0), sync().outcome)
        assertTrue(record().sigilBehind)
    }

    @Test
    fun aPullThatNeedsAProfileAsksForIt() {
        synced()
        source.saves = listOf(remote("theirs"))
        restoreResult = RestoreResult.Refused(Refusal.PickProfile(listOf("1", "2")))
        assertEquals(BackupOutcome.NeedsProfile(listOf("1", "2")), sync().outcome)
    }
}
