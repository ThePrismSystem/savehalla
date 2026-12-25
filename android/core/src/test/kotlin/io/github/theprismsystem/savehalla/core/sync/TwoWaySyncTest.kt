package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupEnvironment
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupPlanner
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.CollectRequest
import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveCollector
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SaveUploader
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.romm.SaveUpload
import io.github.theprismsystem.savehalla.core.romm.StateUpload
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TwoWaySyncTest {
    private val dir: File = Files.createTempDirectory("twoway").toFile()
    private val root = File(dir, "root").also { it.mkdirs() }
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private val settings =
        JsonFileStore(File(dir, "settings.json"), Settings.serializer()) {
            Settings(
                deviceName = "Thor",
                serverUrl = "https://romm.example",
                deviceId = DEVICE,
                backupStarted = true,
                watched = setOf(PKG),
                mode = SyncMode.TWO_WAY,
            )
        }
    private val access = LocalRootAccess()

    /** What pulls write through; a test swaps it to lose the helper mid-pull. */
    private var pullAccess: SaveRootAccess = access
    private var running = emptySet<String>()
    private var collected: CollectResult =
        CollectResult.Collected(
            "save.gci",
            "local-hash",
            "identity",
            true,
            byteArrayOf(1),
            4,
        )
    private val uploads = mutableListOf<SaveUpload>()
    private val stateUploads = mutableListOf<StateUpload>()
    private var refuseUpload: RommException? = null
    private val restores = mutableListOf<RestoreRequest>()
    private var restoreResult: RestoreResult = RestoreResult.Restored("restored-hash", byteArrayOf(2))
    private val source = FakeSource()

    /** Run while a backup collects, or after a restore, as another sync or the player would. */
    private var duringCollect: () -> Unit = {}
    private var afterRestore: () -> Unit = {}

    private val collector =
        object : SaveCollector {
            override fun collect(
                request: CollectRequest,
                into: File,
            ): CollectResult {
                into.writeText("unit")
                duringCollect()
                return collected
            }

            override fun cardIds(
                layout: String,
                saveRoot: String,
                cardPath: String,
            ) = emptyList<String>()

            override fun profiles(
                layout: String,
                saveRoot: String,
            ) = emptyList<String>()

            override fun subdirs(layout: String) = listOf("GC")
        }

    private val uploader =
        object : SaveUploader {
            override suspend fun uploadSave(upload: SaveUpload): RommSave {
                refuseUpload?.let { throw it }
                uploads += upload
                return RommSave(
                    80,
                    upload.fileName,
                    upload.slot,
                    "now",
                    upload.contentHash,
                    upload.romId,
                    upload.emulator,
                    DEVICE,
                )
            }

            override suspend fun uploadState(upload: StateUpload): RommState {
                stateUploads += upload
                return RommState(
                    9,
                    upload.fileName,
                    "now",
                    upload.romId,
                    "romm-${upload.fileName}",
                    upload.emulator,
                    DEVICE,
                )
            }
        }

    private val restorer =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                restores += request
                if (restoreResult is RestoreResult.Restored) File(root, gci(gshe)).writeText("restored save")
                afterRestore()
                return restoreResult
            }
        }

    private inner class FakeSource : SaveSource {
        var saves = listOf<RommSave>()
        var states = listOf<RommState>()
        var fail: RommException? = null
        var downloadFail: RommException? = null
        var stateDownloadFail: RommException? = null
        var listings = 0

        /** Run once a save or state has come down, before anything is written. */
        var duringDownload: () -> Unit = {}
        var duringStateDownload: () -> Unit = {}

        override suspend fun saves(
            romIds: List<Int>,
            slot: String,
            deviceId: String,
        ): List<RommSave> {
            listings++
            fail?.let { throw it }
            return saves.filter { it.romId in romIds && it.slot == slot }
        }

        override suspend fun states(romIds: List<Int>) = states.filter { it.romId in romIds }

        override suspend fun downloadSave(
            id: Int,
            deviceId: String,
            into: File,
        ) {
            downloadFail?.let { throw it }
            into.writeText("unit $id")
            duringDownload()
        }

        override suspend fun downloadState(
            id: Int,
            into: File,
        ) {
            stateDownloadFail?.let { throw it }
            into.writeText("state $id")
            duringStateDownload()
        }
    }

    private val puller =
        PullRunner(
            source,
            restorer,
            records,
            settings::read,
            PullEnvironment(SafetyCopies(File(dir, "safety"), { NOW }), { NOW }, File(dir, "pull")),
        )
    private val twoWay = TwoWaySync(records, TwoWay(source, puller) { it in running })
    private val runner =
        BackupRunner(
            collector,
            uploader,
            records,
            settings::read,
            BackupEnvironment(File(dir, "tmp"), { "5.0" }, { NOW }) { path, into -> access.copy(path, into) },
        )

    init {
        write(gci(gshe), "my save")
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun write(
        path: String,
        text: String,
    ) = File(root, path).also { it.parentFile.mkdirs() }.writeText(text)

    private suspend fun scan(
        from: File = root,
        pkg: String = PKG,
    ): Pair<SaveSnapshot, BackupPlan> {
        val snapshot =
            SaveSnapshot(
                from
                    .walkTopDown()
                    .filter { it.isFile }
                    .map {
                        FileEntry(
                            it.relativeTo(from).invariantSeparatorsPath,
                            false,
                            it.length(),
                            it.lastModified(),
                        )
                    }.associateBy { it.path },
            )
        val located = mapOf(gshe.game.path to listOf(gci(gshe)).filter { it in snapshot.entries })
        val plan =
            BackupPlanner {
                access.sha256("${from.path}/$it")
            }.plan(dolphin, listOf(gshe), located, snapshot, records.read().forPackage(pkg))
        return snapshot to plan
    }

    private fun sync(
        from: File = root,
        pkg: String = PKG,
    ): TwoWayResult =
        runBlocking {
            val (snapshot, plan) = scan(from, pkg)
            val run = EmulatorRun(pkg, dolphin, from.path, snapshot.entries.keys.sorted(), emptyMap())
            val pass = PullPass(run, pullAccess) { pkg !in running }
            twoWay.run(
                TwoWayInput(pass, listOf(gshe), plan, snapshot) { scan(from, pkg) },
                runner,
                DEVICE,
            )
        }

    /** A record of the save in [from] as it is on disk now, synced to [slot] with [hash] by [pkg]. */
    private fun synced(
        hash: String = "synced",
        slot: String = "autosave",
        from: File = root,
        pkg: String = PKG,
    ) = runBlocking {
        val (snapshot, _) = scan(from, pkg)
        records.update {
            it.withGame(gshe.game.path, 1, pkg) { _ ->
                GameRecord(1, snapshot.entries, hash, 1, pkg = pkg, slot = slot)
            }
        }
    }

    private fun changeHere() {
        File(
            root,
            gci(gshe),
        ).also { it.writeText("my newer save") }.setLastModified(System.currentTimeMillis() + 60_000)
    }

    private fun remote(
        hash: String,
        id: Int = 70,
    ) = RommSave(id, "save.zip", "autosave", "2026-12-23T10:00:00", hash, 1, LAYOUT, "dev-2", "Odin")

    private fun record() = assertNotNull(records.read().game(PKG, gshe.game.path))

    private val saveKey = Conflicts.key(PKG, gshe.game.path, null)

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
        assertNull(record().lastError)
    }

    @Test
    fun keepRommsPullsOverTheDevice() {
        synced()
        changeHere()
        source.saves = listOf(remote("theirs"))
        sync()
        records.update { Conflicts.answer(it, saveKey, Choice.KEEP_ROMM) }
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
        records.update { Conflicts.answer(it, saveKey, choice) }
    }

    @Test
    fun failedPullKeepsTheAnswer() {
        answered(Choice.KEEP_ROMM)
        source.downloadFail = RommException.Http(404, "gone")
        assertEquals(0, sync().pulled)
        // Used up, the player would be asked again with no word of why their choice didn't stick.
        assertEquals(Choice.KEEP_ROMM, records.read().answers[saveKey]?.choice)
        assertTrue("404" in record().lastError.orEmpty())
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
        assertNull(record().lastError)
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
        val key = Conflicts.key(PKG, gshe.game.path, 1)
        records.update { Conflicts.answer(it, key, Choice.KEEP_ROMM) }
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
        records.update { Conflicts.answer(it, saveKey, Choice.KEEP_DEVICE) }
        sync()
        assertEquals(true, uploads.single().overwrite)
        assertEquals(emptyList(), restores)
        assertEquals(emptyMap(), records.read().answers)
    }

    @Test
    fun unchangedSaveMissingFromRommIsUploaded() {
        synced(hash = "local-hash", slot = "Thor")
        collected = CollectResult.Collected("save.gci", "local-hash", "identity", false, byteArrayOf(1), 4)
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
        assertEquals(mapOf(1 to "romm-GSHE01.s01", 2 to fakeStateHash(6)), record().stateRemoteHashes)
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
            runBlocking { puller.pullSave(pass, gshe, remote("theirs"), listOf(gci(gshe)), true) }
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
        val conflict = assertNotNull(records.read().conflicts[Conflicts.key(PKG, gshe.game.path, 1)])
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
        assertNotNull(record().lastError)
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
        assertTrue(Conflicts.key(PKG, gshe.game.path, 1) in records.read().conflicts)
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

    @Test
    fun identicalSavesWithNoRecordAreNoConflict() {
        source.saves = listOf(remote("local-hash"))
        sync()
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals(emptyList(), uploads)
        assertEquals("local-hash", record().contentHash)
        changeHere()
        collected = CollectResult.Collected("save.gci", "newer-hash", "identity", true, byteArrayOf(1), 4)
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

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val OTHER = "com.joeyos.dolphinemu"
        const val LAYOUT = "dolphin_standalone"
        const val DEVICE = "dev-1"
        const val NOW = 5_000L
    }
}
