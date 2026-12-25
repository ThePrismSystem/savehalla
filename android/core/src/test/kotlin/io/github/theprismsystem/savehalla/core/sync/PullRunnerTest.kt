package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.StateRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.UnfinishedRestore
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.romm.DownloadNotWritten
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PullRunnerTest {
    private val dir: File = Files.createTempDirectory("pull").toFile()
    private val root = File(dir, "root").also { it.mkdirs() }
    private val tempDir = File(dir, "temp").also { it.mkdirs() }
    private val safetyDir = File(dir, "safety")
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private var settings =
        Settings(serverUrl = "https://romm.example", deviceId = "dev-1", backupStarted = true, watched = setOf(PKG))
    private val source = FakeSource()
    private val restorer = FakeRestorer()
    private val access = LocalRootAccess()
    private val runner =
        PullRunner(
            source,
            restorer,
            records,
            { settings },
            PullEnvironment(SafetyCopies(safetyDir, { NOW }), { NOW }, tempDir),
        )
    private val run = EmulatorRun(PKG, dolphin, root.path, listOf(gci(gshe)), mapOf("SlotA" to "8"))
    private val pass = passOver(access)
    private val remoteSave =
        RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "romm-hash", 1, LAYOUT, "dev-2")
    private val remoteState = RommState(5, "GSHE01.s01", "2026-12-23T10:00:00", 1, md5(STATE_BODY), LAYOUT, "dev-2")

    /** What RomM sends for a state. */
    private var stateBody = STATE_BODY

    init {
        File(root, gci(gshe)).also { it.parentFile.mkdirs() }.writeText("old save")
        File(root, STATE).also { it.parentFile.mkdirs() }.writeText("old state")
        records.write(
            SyncRecords(
                mapOf(
                    GameKey(PKG, gshe.game.path) to GameRecord(1, contentHash = "mine", slot = "autosave", pkg = PKG),
                ),
                sigilState = mapOf(SIGIL_KEY to Base64.getEncoder().encodeToString(byteArrayOf(4))),
            ),
        )
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private inner class FakeSource : SaveSource {
        var fail: Exception? = null
        val downloads = mutableListOf<String>()

        override suspend fun saves(
            romIds: List<Int>,
            slot: String,
            deviceId: String,
        ) = error("not used")

        override suspend fun states(romIds: List<Int>) = error("not used")

        override suspend fun downloadSave(
            id: Int,
            deviceId: String,
            into: File,
        ) {
            fail?.let { throw it }
            downloads += "save $id for $deviceId"
            into.writeText("unit from RomM")
        }

        override suspend fun downloadState(
            id: Int,
            into: File,
        ) {
            fail?.let { throw it }
            downloads += "state $id"
            into.writeBytes(stateBody.toByteArray(Charsets.ISO_8859_1))
        }
    }

    private inner class FakeRestorer : SaveRestorer {
        var result: RestoreResult = RestoreResult.Restored("restored-hash", byteArrayOf(9))
        var writes: String? = "restored save"
        var writesTo = gci(gshe)
        var throws: Exception? = null
        var dies: Error? = null

        /** A file written where there was none, noted first as sigil's file access notes it. */
        var adds: String? = null
        val requests = mutableListOf<Pair<RestoreRequest, String>>()

        override fun restore(
            request: RestoreRequest,
            unit: File,
        ): RestoreResult {
            requests += request to unit.readText()
            adds?.let {
                request.note(File(root, it).path)
                File(root, it).writeText("added")
            }
            writes?.takeIf { writesTo != adds }?.let { File(root, writesTo).writeText(it) }
            throws?.let { throw it }
            dies?.let { throw it }
            return result
        }
    }

    private fun pullSave(overwriteLocal: Boolean = false) =
        runBlocking { runner.pullSave(pass, gshe, remoteSave, listOf(gci(gshe)), overwriteLocal) }

    /** A pull over [access] of an emulator that stays closed. */
    private fun passOver(access: SaveRootAccess) = PullPass(run, access) { true }

    private fun pullState(
        remote: RommState = remoteState,
        over: PullPass = pass,
        seen: FileEntry? = File(root, STATE).takeIf { it.isFile }?.let { entryOf(it) },
    ) = runBlocking {
        runner.pullState(over, gshe, StateDecision(1, STATE, SyncAction.DOWNLOAD, remote), remote, seen)
    }

    private fun entryOf(file: File) = FileEntry(file.name, false, file.length(), file.lastModified())

    private fun record() = assertNotNull(records.read().game(PKG, gshe.game.path))

    private fun pendingPutBack() = records.read().pendingPutBacks[GameKey(PKG, gshe.game.path)]

    private fun kept(): List<File> = safetyDir.listFiles().orEmpty().toList()

    @Test
    fun pullsANewerSaveAfterASafetyCopy() {
        assertEquals(PullOutcome.Pulled, pullSave())
        assertEquals("restored save", File(root, gci(gshe)).readText())
        assertEquals("old save", File(kept().single(), gci(gshe)).readText())
        assertEquals(listOf("save 70 for dev-1"), source.downloads)
        val (request, unit) = restorer.requests.single()
        assertEquals("unit from RomM", unit)
        assertEquals(false, request.overwriteLocal)
        assertEquals("save.zip", request.unitName)
        assertEquals(LAYOUT, request.collect.layout)
        assertEquals(root.path, request.collect.saveRoot)
        assertEquals(listOf(gci(gshe)), request.collect.listing)
        assertEquals(mapOf("SlotA" to "8"), request.collect.options)
        assertEquals(listOf<Byte>(4), request.collect.state?.toList())
        val saved = record()
        // The base the next sync compares with is RomM's hash, which another client may not have made with sigil.
        assertEquals("romm-hash", saved.contentHash)
        assertEquals("autosave", saved.slot)
        assertEquals(NOW, saved.pulledAtMs)
        assertNull(saved.problem)
        assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(9)), records.read().sigilState[SIGIL_KEY])
        assertEquals(emptyList(), tempDir.listFiles().orEmpty().toList())
    }

    @Test
    fun overwriteLocalReachesSigil() {
        pullSave(overwriteLocal = true)
        assertEquals(
            true,
            restorer.requests
                .single()
                .first.overwriteLocal,
        )
    }

    @Test
    fun conflictFromSigilChangesNothing() {
        restorer.result = RestoreResult.Conflict
        restorer.writes = null
        assertEquals(PullOutcome.Conflict, pullSave())
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals("mine", record().contentHash)
        assertNull(record().pulledAtMs)
    }

    private fun restoreVersion() = runBlocking { runner.restoreVersion(pass, gshe, remoteSave, listOf(gci(gshe))) }

    @Test
    fun restoredVersionReplacesTheSaveWithoutAsking() {
        assertEquals(PullOutcome.Pulled, restoreVersion())
        assertTrue(
            restorer.requests
                .single()
                .first.overwriteLocal,
        )
        assertEquals("restored save", File(root, gci(gshe)).readText())
        assertEquals("old save", File(kept().single(), gci(gshe)).readText())
    }

    @Test
    fun restoredVersionIsNotedSoTheNextSyncUploadsIt() {
        restoreVersion()
        assertTrue(record().putBackHere)
        assertEquals("mine", record().contentHash)
        assertNull(record().pulledAtMs)
        val state = records.read().sigilState.getValue(SIGIL_KEY)
        // Sigil knows this save now, so a later pull compares with it and not with the one before.
        assertEquals(listOf<Byte>(9), Base64.getDecoder().decode(state).toList())
    }

    @Test
    fun failedVersionRestorePutsTheSafetyCopyBack() {
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        restorer.writes = "half written"
        assertIs<PullOutcome.Failed>(restoreVersion())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun failedRestoreKeepsTheRecordAndTheSafetyCopy() {
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        restorer.writes = "half written"
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals("mine", record().contentHash)
        assertEquals("IO: disk full", record().problem)
        assertEquals("old save", File(kept().single(), gci(gshe)).readText())
    }

    @Test
    fun restorerThatThrowsGetsItsCopyPutBack() {
        restorer.writes = "half written"
        restorer.throws = IOException("the helper couldn't write")
        assertEquals(PullOutcome.Failed("IO: the helper couldn't write"), pullSave())
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals("IO: the helper couldn't write", record().problem)
    }

    @Test
    fun failedPutBackIsRetriedFirst() {
        var writable = false
        val flaky =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) = if (writable) access.write(path, from) else throw IOException("helper gone")
            }
        restorer.writes = "half written"
        restorer.throws = IOException("helper gone")
        val outcome =
            runBlocking { runner.pullSave(passOver(flaky), gshe, remoteSave, listOf(gci(gshe)), false) }
        assertEquals(PullOutcome.Incomplete, outcome)
        assertEquals("half written", File(root, gci(gshe)).readText())
        assertEquals(PullRunner.INCOMPLETE, record().problem)
        assertEquals(kept().single().path, pendingPutBack())

        runBlocking { runner.putBacks.pending(PKG, flaky) }
        assertEquals(kept().single().path, pendingPutBack())

        writable = true
        runBlocking { runner.putBacks.pending(PKG, flaky) }
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertNull(pendingPutBack())
        assertNull(record().problem)
    }

    @Test
    fun putBackLeavesASaveThePlayerChangedSince() {
        var writable = false
        val flaky =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) = if (writable) access.write(path, from) else throw IOException("helper gone")
            }
        restorer.writes = "half written"
        restorer.throws = IOException("helper gone")
        runBlocking { runner.pullSave(passOver(flaky), gshe, remoteSave, listOf(gci(gshe)), false) }
        // The emulator ran on the half-written save, and the player saved.
        File(root, gci(gshe)).writeText("played on")
        writable = true
        runBlocking { runner.putBacks.pending(PKG, flaky) }
        assertEquals("played on", File(root, gci(gshe)).readText())
        assertNull(pendingPutBack())
        assertNull(record().problem)
        assertEquals("old save", File(kept().single(), gci(gshe)).readText())
    }

    @Test
    fun restorerRuntimeErrorGetsItsCopyPutBack() {
        restorer.writes = "half written"
        restorer.throws = IllegalStateException("sigil broke")
        val outcome =
            runBlocking { runner.pullSave(pass, gshe, remoteSave, listOf(gci(gshe)), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun stateCopyIsKeptWhenStatFails() {
        val unsure =
            object : SaveRootAccess by access {
                override suspend fun exists(path: String): Boolean = throw IOException("can't tell")
            }
        val outcome = pullState(over = passOver(unsure))
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("old state", File(root, STATE).readText())
    }

    @Test
    fun failedRestoreOnASharedCardPutsTheWholeCardBack() {
        val card = "GC/MemoryCardA.USA.59.raw"
        File(root, card).also { it.parentFile.mkdirs() }.writeText("both games")
        restorer.writesTo = card
        restorer.writes = "half written"
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        val outcome = runBlocking { runner.pullSave(pass, gshe, remoteSave, listOf(card), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("both games", File(root, card).readText())
        assertEquals("both games", File(kept().single(), card).readText())
    }

    @Test
    fun refusedRestoreIsRecorded() {
        restorer.result = RestoreResult.Refused(Refusal.Other("NO_SPACE", null))
        restorer.writes = null
        assertEquals(PullOutcome.Failed("NO_SPACE"), pullSave())
        assertEquals("NO_SPACE", record().problem)
    }

    @Test
    fun failedDownloadChangesNothing() {
        source.fail = RommException.Http(404, "Save with ID 70 not found")
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals(emptyList(), restorer.requests)
        assertEquals(emptyList(), kept())
        assertEquals("RomM answered 404: Save with ID 70 not found", record().problem)
    }

    @Test
    fun downloadThatCantBeWrittenFailsThePull() {
        source.fail = DownloadNotWritten(File("unit.zip"), IOException("No space left on device"))
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals(emptyList(), restorer.requests)
        assertEquals("Couldn't write unit.zip on this device: No space left on device", record().problem)
    }

    @Test
    fun unauthorizedSignsOut() {
        source.fail = RommException.Unauthorized()
        assertEquals(PullOutcome.SignedOut, pullSave())
        assertEquals(PullOutcome.SignedOut, pullState())
    }

    @Test
    fun unreachableAsksForRetry() {
        source.fail = RommException.Unreachable(IOException("down"))
        assertIs<PullOutcome.Retry>(pullSave())
        source.fail = RommException.Http(503, null)
        assertIs<PullOutcome.Retry>(pullState())
    }

    @Test
    fun signedOutPullsNothing() {
        settings = settings.copy(signedOut = true)
        assertEquals(PullOutcome.SignedOut, pullSave())
        assertEquals(emptyList(), source.downloads)
    }

    @Test
    fun saveOfAGameWithoutARecordStartsOne() {
        records.write(SyncRecords())
        assertEquals(PullOutcome.Pulled, pullSave())
        assertEquals(1, record().romId)
        assertEquals(PKG, record().pkg)
    }

    @Test
    fun htmlPageInsteadOfAStateIsNotWritten() {
        // A proxy's sign-in page, sent with a 200 in place of the state.
        stateBody = "<html>Sign in to continue</html>"
        assertIs<PullOutcome.Failed>(pullState())
        assertEquals("old state", File(root, STATE).readText())
        assertEquals(emptyList(), kept())
        assertEquals(emptyMap(), record().states)
        assertTrue("GSHE01.s01" in record().errors.states[STATE].orEmpty(), record().problem)
    }

    @Test
    fun stateListedWithoutAHashIsWritten() {
        val unhashed = remoteState.copy(contentHash = null)
        stateBody = "a state from an older RomM"
        assertEquals(PullOutcome.Pulled, pullState(unhashed))
        assertEquals("a state from an older RomM", File(root, STATE).readText())
    }

    @Test
    fun zippedStateIsWrittenWithoutTheCheck() {
        // RomM hashes a zipped state its own way, so SaveHalla can't compare it.
        val zip = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(zip).use {
            it.putNextEntry(java.util.zip.ZipEntry("state.bin"))
            it.write(1)
        }
        stateBody = zip.toString(Charsets.ISO_8859_1)
        assertEquals(PullOutcome.Pulled, pullState())
    }

    @Test
    fun pulledStateHashesLikeABackup() {
        assertEquals(PullOutcome.Pulled, pullState())
        // The next backup compares this with the file's own hash; any other format uploads the state again.
        val onDevice = runBlocking { access.sha256(File(root, STATE).path) }
        assertEquals(onDevice, record().states[STATE]?.sha256)
    }

    @Test
    fun pullsAStateIntoItsSlot() {
        assertEquals(PullOutcome.Pulled, pullState())
        assertEquals("state from RomM", File(root, STATE).readText())
        assertEquals("old state", File(kept().single(), STATE).readText())
        assertEquals(mapOf(STATE to StateRecord(1, sha256("state from RomM"), md5(STATE_BODY))), record().states)
        assertEquals(listOf("state 5"), source.downloads)
    }

    @Test
    fun aPulledStateLeavesTheSavesError() {
        source.fail = RommException.Http(404, null)
        pullSave()
        pullState()
        assertEquals(setOf(STATE), record().errors.states.keys)
        source.fail = null
        assertEquals(PullOutcome.Pulled, pullState())
        assertEquals(GameErrors(pull = "RomM answered 404"), record().errors)
        assertEquals(PullOutcome.Pulled, pullSave())
        assertNull(record().problem)
    }

    @Test
    fun newStateNeedsNoSafetyCopy() {
        File(root, STATE).delete()
        assertEquals(PullOutcome.Pulled, pullState())
        assertEquals("state from RomM", File(root, STATE).readText())
        assertEquals(emptyList(), kept())
    }

    @Test
    fun stateThatCannotBeWrittenIsRecorded() {
        val broken =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ): Unit = throw IOException("read-only")
            }
        val outcome = pullState(over = passOver(broken))
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("old state", File(root, STATE).readText())
        assertTrue("read-only" in record().errors.states[STATE].orEmpty())
        assertEquals(emptyMap(), record().states)
    }

    @Test
    fun releasedHoldStopsThePullBeforeWriting() {
        // The helper let the emulator run while RomM's save was downloading: writing now would be under it.
        val outcome =
            runBlocking { runner.pullSave(PullPass(run, access) { false }, gshe, remoteSave, listOf(gci(gshe)), false) }
        assertEquals(PullOutcome.Running, outcome)
        assertEquals(emptyList(), restorer.requests)
        assertEquals(emptyList(), kept())
        assertEquals(PullOutcome.Running, pullState(over = PullPass(run, access) { false }))
        assertEquals("old state", File(root, STATE).readText())
    }

    @Test
    fun emulatorStartedDuringTheSafetyCopyIsNotWrittenUnder() {
        var asked = 0
        val closing = PullPass(run, access) { asked++ == 0 }
        val outcome = runBlocking { runner.pullSave(closing, gshe, remoteSave, listOf(gci(gshe)), false) }
        assertEquals(PullOutcome.Running, outcome)
        assertEquals(emptyList(), restorer.requests)
        assertEquals(emptyList(), kept())
        assertNull(pendingPutBack())
    }

    @Test
    fun stateChangedSinceThePlanIsNotReplaced() {
        assertEquals(PullOutcome.Conflict, pullState(seen = FileEntry(STATE, false, 1, 1)))
        assertEquals(PullOutcome.Conflict, pullState(seen = null))
        assertEquals("old state", File(root, STATE).readText())
    }

    @Test
    fun filesTheRestoreAddedGoWithAFailedOne() {
        val added = "GC/USA/Card A/01-GSHE-Second.gci"
        restorer.adds = added
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertFalse(File(root, added).exists())
    }

    @Test
    fun failedRestoreOntoNoSaveLeavesNothing() {
        File(root, gci(gshe)).delete()
        restorer.adds = gci(gshe)
        // Not sigil's I/O error, but files were written before it.
        restorer.result = RestoreResult.Refused(Refusal.Other("OOM", null))
        val bare = PullPass(run.copy(listing = emptyList()), access) { true }
        val outcome = runBlocking { runner.pullSave(bare, gshe, remoteSave, emptyList(), false) }
        assertEquals(PullOutcome.Failed("OOM"), outcome)
        assertFalse(File(root, gci(gshe)).exists())
        assertEquals(emptyList(), kept())
        assertNull(pendingPutBack())
    }

    @Test
    fun saveWhereThereWasNoneKeepsNoEmptyCopy() {
        val outcome = runBlocking { runner.pullSave(pass, gshe, remoteSave, emptyList(), false) }
        assertEquals(PullOutcome.Pulled, outcome)
        assertEquals(emptyList(), kept())
        assertNull(pendingPutBack())
    }

    @Test
    fun pulledSaveSettlesWhatWasAskedAboutIt() {
        val key = ConflictKey(GameKey(PKG, gshe.game.path))
        records.update {
            it.copy(
                conflicts = mapOf(key to Conflict(gshe.game.path, 1, PKG)),
                answers = mapOf(key to Answer(Choice.KEEP_ROMM, remoteId = 70)),
            )
        }
        pullSave()
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals(emptyMap(), records.read().answers)
        assertEquals(remoteSave.updatedAt, record().syncedSaveAt)
    }

    private fun restoreCopy(
        copy: SafetyCopy,
        replaced: List<String>,
    ) = runBlocking { runner.restoreCopy(pass, gshe, copy, replaced) }

    @Test
    fun safetyCopyGoesBackInPlaceOfTheSave() {
        pullSave()
        val copy = SafetyCopies(safetyDir, { NOW }).of(gshe.game.path).single()
        val extra = File(root, "GC/USA/Card A/01-GSHE-Extra.gci").apply { writeText("made since") }
        assertEquals(PullOutcome.Pulled, restoreCopy(copy, listOf(gci(gshe), "GC/USA/Card A/01-GSHE-Extra.gci")))
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertFalse(extra.exists())
        // What it replaced is kept too, so this can be taken back.
        val second = SafetyCopies(safetyDir, { NOW }).of(gshe.game.path).first { it != copy }
        assertEquals("restored save", File(second.folder, gci(gshe)).readText())
        // The record says nothing of it, so the next sync uploads the save as the newest.
        assertEquals("romm-hash", record().contentHash)
    }

    @Test
    fun safetyCopyThatIsGoneIsNotRestored() {
        pullSave()
        val copy = SafetyCopies(safetyDir, { NOW }).of(gshe.game.path).single()
        copy.folder.deleteRecursively()
        assertIs<PullOutcome.Failed>(restoreCopy(copy, listOf(gci(gshe))))
        assertEquals("restored save", File(root, gci(gshe)).readText())
    }

    @Test
    fun safetyCopyIsNotRestoredUnderARunningEmulator() {
        pullSave()
        val copy = SafetyCopies(safetyDir, { NOW }).of(gshe.game.path).single()
        val open = PullPass(run, access) { false }
        assertEquals(
            PullOutcome.Running,
            runBlocking { runner.restoreCopy(open, gshe, copy, listOf(gci(gshe))) },
        )
        assertEquals("restored save", File(root, gci(gshe)).readText())
    }

    @Test
    fun helperGoneEndsTheRunForARetry() {
        val gone =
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
        val lost = passOver(gone)
        assertFailsWith<HelperGone> {
            runBlocking {
                runner.pullSave(
                    lost,
                    gshe,
                    remoteSave,
                    listOf(gci(gshe)),
                    false,
                )
            }
        }
        assertFailsWith<HelperGone> { pullState(over = lost) }
        // The helper going away is no fault of the game's, so nothing is noted against it.
        assertNull(records.read().game(PKG, gshe.game.path)?.problem)
    }

    @Test
    fun gameWithoutAnIdIsNotPulled() {
        val nameless = gshe.copy(game = gshe.game.copy(identity = null))
        val outcome = runBlocking { runner.pullSave(pass, nameless, remoteSave, listOf(gci(gshe)), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals(emptyList(), source.downloads)
    }

    @Test
    fun saveThatCannotBeCopiedIsNotReplaced() {
        val unreadable =
            object : SaveRootAccess by access {
                override suspend fun copy(
                    path: String,
                    into: File,
                ): Unit = throw IOException("unreadable")
            }
        val outcome =
            runBlocking { runner.pullSave(passOver(unreadable), gshe, remoteSave, listOf(gci(gshe)), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals(emptyList(), restorer.requests)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun md5(text: String) =
        java.security.MessageDigest
            .getInstance("MD5")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    @Test
    fun aPullEndsWhatAPutBackLeftToDo() {
        records.update { all ->
            all.copy(games = all.games.mapValues { it.value.copy(putBackHere = true, sigilBehind = true) })
        }
        pullSave()
        // Sigil would call the save here changed, but the record says it's in RomM.
        assertTrue(
            restorer.requests
                .single()
                .first.overwriteLocal,
        )
        assertEquals(false to false, record().putBackHere to record().sigilBehind)
    }

    @Test
    fun aProfileToPickLeavesTheSaveAndAsks() {
        restorer.writes = null
        restorer.result = RestoreResult.Refused(Refusal.PickProfile(listOf("1", "2")))
        assertEquals(PullOutcome.NeedsProfile(listOf("1", "2")), pullSave())
        assertNull(pendingPutBack())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun sigilsWordOnAStoppedRestoreIsKeptWhileItsCopyWaits() {
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full", byteArrayOf(7)))
        val full =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ): Unit = throw IOException("no space")
            }
        val outcome =
            runBlocking { runner.pullSave(passOver(full), gshe, remoteSave, listOf(gci(gshe)), false) }
        assertEquals(PullOutcome.Incomplete, outcome)
        val unfinished = records.read().unfinished.getValue(GameKey(PKG, gshe.game.path))
        assertEquals(UnfinishedRestore(SIGIL_KEY, Base64.getEncoder().encodeToString(byteArrayOf(7))), unfinished)
    }

    /** A pull into an emulator that names a card after the game's title, for [file] with no card there. */
    private fun pullCard(
        file: String,
        type: String,
    ): PullOutcome {
        val named = run.copy(definition = dolphin.copy(cardsNamedByTitle = true), options = mapOf("Card1Type" to type))
        val game = gshe.copy(game = gshe.game.copy(path = file), contentPath = file)
        return runBlocking {
            runner.pullSave(PullPass(named, access) { true }, game, remoteSave, emptyList(), false)
        }
    }

    private fun namedAfter() =
        restorer.requests
            .single()
            .first.collect.contentPath

    @Test
    fun aFirstCardIsNamedAsTheEmulatorWill() {
        assertEquals(PullOutcome.Pulled, pullCard("/g/Lunar (USA) (Disc 1).chd", "PerGameTitle"))
        assertEquals("Lunar (USA).cue", namedAfter())
    }

    @Test
    fun aCardNamedAfterTheFileKeepsTheFilesName() {
        assertEquals(PullOutcome.Pulled, pullCard("/g/lunar.chd", "PerGameFileTitle"))
        assertEquals("/g/lunar.chd", namedAfter())
    }

    @Test
    fun aFirstCardWhoseTitleCantBeToldIsNotMade() {
        val outcome = assertIs<PullOutcome.Failed>(pullCard("/g/lunar.chd", "PerGameTitle"))
        assertTrue("Save once in the game" in outcome.reason, outcome.reason)
        assertEquals(emptyList(), restorer.requests)
    }

    @Test
    fun anotherEmulatorsVersionIsNotRestored() {
        val theirs = remoteSave.copy(emulator = "gambatte")
        val outcome = runBlocking { runner.restoreVersion(pass, gshe, theirs, listOf(gci(gshe))) }
        assertEquals(PullOutcome.Failed("Another emulator made this save, and this one can't read it."), outcome)
        assertEquals(emptyList(), source.downloads)
    }

    @Test
    fun aStoppedRestoreSigilSaysNothingOfLeavesNoNote() {
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        pullSave()
        assertEquals(emptyMap(), records.read().unfinished)
    }

    private companion object {
        val SIGIL_KEY = SigilStateKey(PKG, "gamecube", LAYOUT)
        const val PKG = "org.dolphinemu.dolphinemu"
        const val LAYOUT = "dolphin_standalone"
        const val STATE = "StateSaves/GSHE01.s01"
        const val STATE_BODY = "state from RomM"
        const val NOW = 5_000L
    }

    @Test
    fun restoreCutOffByTheProcessDyingIsPutBackNext() {
        restorer.writes = "half written"
        // An Error, unlike an exception, ends the restore without any handling, as a killed process does.
        restorer.dies = OutOfMemoryError("killed")
        assertFailsWith<OutOfMemoryError> { pullSave() }
        assertEquals("half written", File(root, gci(gshe)).readText())
        runBlocking { runner.putBacks.pending(PKG, access) }
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun saveOfTheWrongSizeIsNotRestored() {
        val listed = remoteSave.copy(sizeBytes = 4_096)
        val outcome = runBlocking { runner.pullSave(pass, gshe, listed, listOf(gci(gshe)), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals(emptyList(), restorer.requests)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun saveWithoutRommsHashRecordsItsId() {
        val unhashed = remoteSave.copy(contentHash = null)
        assertEquals(
            PullOutcome.Pulled,
            runBlocking { runner.pullSave(pass, gshe, unhashed, listOf(gci(gshe)), false) },
        )
        assertNull(record().contentHash)
        assertEquals(unhashed.id, record().pulledSaveId)
    }
}
