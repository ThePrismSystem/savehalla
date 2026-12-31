package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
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

/** One emulator with one game, a RomM and a restorer that do what each test says. */
abstract class PullRunnerFixture {
    protected val dir: File = Files.createTempDirectory("pull").toFile()
    protected val root = File(dir, "root").also { it.mkdirs() }
    protected val tempDir = File(dir, "temp").also { it.mkdirs() }
    protected val safetyDir = File(dir, "safety")
    protected val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    protected var settings =
        Settings(serverUrl = "https://romm.example", deviceId = "dev-1", backupStarted = true, watched = setOf(PKG))
    protected val source = FakeSource()
    protected val restorer = FakeRestorer()
    protected val access = LocalRootAccess()
    protected val runner =
        PullRunner(
            source,
            restorer,
            records,
            { settings },
            PullEnvironment(SafetyCopies(safetyDir, { NOW }), { NOW }, tempDir),
        )
    protected val run = EmulatorRun(PKG, dolphin, root.path, listOf(gci(gshe)), mapOf("SlotA" to "8"))
    protected val pass = passOver(access)
    protected val remoteSave =
        RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "romm-hash", 1, LAYOUT, "dev-2")
    protected val remoteState = RommState(5, "GSHE01.s01", "2026-12-23T10:00:00", 1, md5(STATE_BODY), LAYOUT, "dev-2")

    /** What RomM sends for a state. */
    protected var stateBody = STATE_BODY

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

    protected inner class FakeSource : SaveSource {
        var fail: Exception? = null
        val downloads = mutableListOf<String>()

        /** What RomM sends for a save. */
        var unit = "unit from RomM".toByteArray()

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
            into.writeBytes(unit)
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

    protected inner class FakeRestorer : SaveRestorer {
        var result: RestoreResult = RestoreResult.Restored(byteArrayOf(9))
        var writes: String? = "restored save"
        var writesTo = gci(gshe)
        var throws: Exception? = null
        var dies: Error? = null

        /** A file written where there was none, noted first as sigil's file access notes it. */
        var adds: String? = null

        /** The full path of a file noted as about to be written, without a write. */
        var notes: String? = null
        var afterNote: () -> Unit = {}
        val requests = mutableListOf<Pair<RestoreRequest, String>>()

        override fun restore(
            request: RestoreRequest,
            unit: File,
        ): RestoreResult {
            requests += request to unit.readText()
            notes?.let {
                request.note(it)
                afterNote()
            }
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

    protected fun pullSave(overwriteLocal: Boolean = false) =
        runBlocking { runner.pullSave(pass, gshe, remoteSave, here(gci(gshe)), overwriteLocal) }

    /** A pull over [access] of an emulator that stays closed. */
    protected fun passOver(access: SaveRootAccess) = PullPass(run, access) { true }

    protected fun pullState(
        remote: RommState = remoteState,
        over: PullPass = pass,
        seen: FileEntry? = File(root, STATE).takeIf { it.isFile }?.let { entryOf(it) },
    ) = runBlocking {
        runner.pullState(over, gshe, StateDecision(1, STATE, SyncAction.DOWNLOAD, remote), remote, seen)
    }

    protected fun entryOf(file: File) = FileEntry(file.name, false, file.length(), file.lastModified())

    protected fun record() = assertNotNull(records.read().game(PKG, gshe.game.path))

    protected fun pendingPutBack() = records.read().pendingPutBacks[GameKey(PKG, gshe.game.path)]

    protected fun kept(): List<File> = safetyDir.listFiles().orEmpty().toList()

    protected fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    protected fun md5(text: String) =
        java.security.MessageDigest
            .getInstance("MD5")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    protected fun here(vararg paths: String) = SaveFiles(paths.toList())

    protected companion object {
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
        val outcome = runBlocking { runner.pullSave(pass, gshe, listed, here(gci(gshe)), false) }
        assertIs<PullOutcome.Failed>(outcome)
        assertEquals(emptyList(), restorer.requests)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun saveWithoutRommsHashRecordsItsId() {
        val unhashed = remoteSave.copy(contentHash = null)
        assertEquals(
            PullOutcome.Pulled,
            runBlocking { runner.pullSave(pass, gshe, unhashed, here(gci(gshe)), false) },
        )
        assertNull(record().contentHash)
        assertEquals(unhashed.id, record().pulledSaveId)
    }
}
