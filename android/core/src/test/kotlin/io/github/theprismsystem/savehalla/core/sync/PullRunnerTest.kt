package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.recordKey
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
    private val pass = PullPass(run, access)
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
                    recordKey(PKG, gshe.game.path) to GameRecord(1, contentHash = "mine", slot = "autosave", pkg = PKG),
                ),
                sigilState = mapOf("gamecube/$LAYOUT" to Base64.getEncoder().encodeToString(byteArrayOf(4))),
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
        val requests = mutableListOf<Pair<RestoreRequest, String>>()

        override fun restore(
            request: RestoreRequest,
            unit: File,
        ): RestoreResult {
            requests += request to unit.readText()
            writes?.let { File(root, writesTo).writeText(it) }
            throws?.let { throw it }
            return result
        }
    }

    private fun pullSave(overwriteLocal: Boolean = false) =
        runBlocking { runner.pullSave(pass, gshe, remoteSave, listOf(gci(gshe)), overwriteLocal) }

    private fun pullState() = runBlocking { runner.pullState(pass, gshe, 1, STATE, remoteState) }

    private fun record() = assertNotNull(records.read().game(PKG, gshe.game.path))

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
        assertNull(saved.lastError)
        assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(9)), records.read().sigilState["gamecube/$LAYOUT"])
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
    fun restoredVersionLeavesTheRecordSoTheNextSyncUploadsIt() {
        restoreVersion()
        assertEquals("mine", record().contentHash)
        assertNull(record().pulledAtMs)
        val state = records.read().sigilState.getValue("gamecube/$LAYOUT")
        assertEquals(listOf<Byte>(4), Base64.getDecoder().decode(state).toList())
    }

    @Test
    fun failedVersionRestorePutsTheSafetyCopyBack() {
        restorer.result = RestoreResult.Refused("IO", "disk full")
        restorer.writes = "half written"
        assertIs<PullOutcome.Failed>(restoreVersion())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun failedRestoreKeepsTheRecordAndTheSafetyCopy() {
        restorer.result = RestoreResult.Refused("IO", "disk full")
        restorer.writes = "half written"
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals("mine", record().contentHash)
        assertEquals("IO: disk full", record().lastError)
        assertEquals("old save", File(kept().single(), gci(gshe)).readText())
    }

    @Test
    fun restorerThatThrowsGetsItsCopyPutBack() {
        restorer.writes = "half written"
        restorer.throws = IOException("the helper couldn't write")
        assertEquals(PullOutcome.Failed("IO: the helper couldn't write"), pullSave())
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals("IO: the helper couldn't write", record().lastError)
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
            runBlocking { runner.pullSave(PullPass(run, flaky), gshe, remoteSave, listOf(gci(gshe)), false) }
        assertEquals(PullOutcome.Failed(PullRunner.INCOMPLETE), outcome)
        assertEquals("half written", File(root, gci(gshe)).readText())
        assertEquals(PullRunner.INCOMPLETE, record().lastError)
        assertEquals(kept().single().path, record().pendingPutBack)

        runBlocking { runner.putBacks.pending(PKG, flaky) }
        assertEquals(kept().single().path, record().pendingPutBack)

        writable = true
        runBlocking { runner.putBacks.pending(PKG, flaky) }
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertNull(record().pendingPutBack)
        assertNull(record().lastError)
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
        runBlocking { runner.pullSave(PullPass(run, flaky), gshe, remoteSave, listOf(gci(gshe)), false) }
        // The emulator ran on the half-written save, and the player saved.
        File(root, gci(gshe)).writeText("played on")
        writable = true
        runBlocking { runner.putBacks.pending(PKG, flaky) }
        assertEquals("played on", File(root, gci(gshe)).readText())
        assertNull(record().pendingPutBack)
        assertNull(record().lastError)
        assertEquals("old save", File(kept().single(), gci(gshe)).readText())
    }

    @Test
    fun restorerRuntimeErrorGetsItsCopyPutBack() {
        restorer.writes = "half written"
        restorer.throws = IllegalStateException("sigil broke")
        val outcome =
            runBlocking { runner.pullSave(PullPass(run, access), gshe, remoteSave, listOf(gci(gshe)), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun stateCopyIsKeptWhenStatFails() {
        val unsure =
            object : SaveRootAccess by access {
                override suspend fun exists(path: String): Boolean = throw IOException("can't tell")
            }
        val outcome = runBlocking { runner.pullState(PullPass(run, unsure), gshe, 1, STATE, remoteState) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("old state", File(root, STATE).readText())
    }

    @Test
    fun failedRestoreOnASharedCardPutsTheWholeCardBack() {
        val card = "GC/MemoryCardA.USA.59.raw"
        File(root, card).also { it.parentFile.mkdirs() }.writeText("both games")
        restorer.writesTo = card
        restorer.writes = "half written"
        restorer.result = RestoreResult.Refused("IO", "disk full")
        val outcome = runBlocking { runner.pullSave(pass, gshe, remoteSave, listOf(card), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("both games", File(root, card).readText())
        assertEquals("both games", File(kept().single(), card).readText())
    }

    @Test
    fun refusedRestoreIsRecorded() {
        restorer.result = RestoreResult.Refused("NO_SPACE", null)
        restorer.writes = null
        assertEquals(PullOutcome.Failed("NO_SPACE"), pullSave())
        assertEquals("NO_SPACE", record().lastError)
    }

    @Test
    fun failedDownloadChangesNothing() {
        source.fail = RommException.Http(404, "Save with ID 70 not found")
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals(emptyList(), restorer.requests)
        assertEquals(emptyList(), kept())
        assertEquals("RomM answered 404: Save with ID 70 not found", record().lastError)
    }

    @Test
    fun downloadThatCantBeWrittenFailsThePull() {
        source.fail = DownloadNotWritten(File("unit.zip"), IOException("No space left on device"))
        assertIs<PullOutcome.Failed>(pullSave())
        assertEquals(emptyList(), restorer.requests)
        assertEquals("Couldn't write unit.zip on this device: No space left on device", record().lastError)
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
        assertEquals(emptyMap(), record().stateHashes)
        assertTrue("GSHE01.s01" in record().lastError.orEmpty(), record().lastError)
    }

    @Test
    fun stateListedWithoutAHashIsWritten() {
        val unhashed = remoteState.copy(contentHash = null)
        stateBody = "a state from an older RomM"
        assertEquals(PullOutcome.Pulled, runBlocking { runner.pullState(pass, gshe, 1, STATE, unhashed) })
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
        assertEquals(mapOf(1 to onDevice), record().stateHashes)
    }

    @Test
    fun pullsAStateIntoItsSlot() {
        assertEquals(PullOutcome.Pulled, pullState())
        assertEquals("state from RomM", File(root, STATE).readText())
        assertEquals("old state", File(kept().single(), STATE).readText())
        assertEquals(mapOf(1 to sha256("state from RomM")), record().stateHashes)
        assertEquals(mapOf(1 to md5(STATE_BODY)), record().stateRemoteHashes)
        assertEquals(listOf("state 5"), source.downloads)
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
        val outcome = runBlocking { runner.pullState(PullPass(run, broken), gshe, 1, STATE, remoteState) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals("old state", File(root, STATE).readText())
        assertTrue(record().lastError.orEmpty().contains("read-only"))
        assertEquals(emptyMap(), record().stateHashes)
    }

    @Test
    fun releasedHoldStopsThePullBeforeWriting() {
        // The helper let the emulator run while RomM's save was downloading: writing now would be under it.
        val outcome =
            runBlocking { runner.pullSave(PullPass(run, access) { false }, gshe, remoteSave, listOf(gci(gshe)), false) }
        assertEquals(PullOutcome.Conflict, outcome)
        assertEquals(emptyList(), restorer.requests)
        assertEquals(emptyList(), kept())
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
        val lost = PullPass(run, gone)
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
        assertFailsWith<HelperGone> { runBlocking { runner.pullState(lost, gshe, 1, STATE, remoteState) } }
        // The helper going away is no fault of the game's, so nothing is noted against it.
        assertNull(records.read().game(PKG, gshe.game.path)?.lastError)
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
            runBlocking { runner.pullSave(PullPass(run, unreadable), gshe, remoteSave, listOf(gci(gshe)), false) }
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

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val LAYOUT = "dolphin_standalone"
        const val STATE = "StateSaves/GSHE01.s01"
        const val STATE_BODY = "state from RomM"
        const val NOW = 5_000L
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
