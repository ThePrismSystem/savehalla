package io.github.theprismsystem.savehalla.core.sync
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class VersionsTest {
    private val dir: File = Files.createTempDirectory("versions").toFile()
    private val root = File(dir, "root").also { it.mkdirs() }
    private val safetyDir = File(dir, "safety")
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private var settings =
        Settings(serverUrl = "https://romm.example", deviceId = "dev-1", backupStarted = true, watched = setOf(PKG))
    private val source = Source()
    private val restorer = Restorer()
    private var running = false
    private var helperGone = false
    private var unreachable: RommException? = null
    private val runner =
        PullRunner(source, restorer, records, {
            settings
        }, PullEnvironment(SafetyCopies(safetyDir, { NOW }), { NOW }, File(dir, "tmp")))
    private val run = EmulatorRun(PKG, dolphin, root.path, listOf(gci(gshe)), emptyMap())
    private val entry = FileEntry(gci(gshe), false, 8, 1)
    private val glance =
        LaunchGlance(
            run,
            listOf(gshe),
            BackupPlan(
                emptyList(),
                emptyList(),
                mapOf(
                    gshe.game.path to mapOf(gci(gshe) to entry),
                ),
            ),
        )
    private val versions =
        Versions(runner, LocalRootAccess(), {
            if (it ==
                PKG
            ) {
                listOf(glance)
            } else {
                emptyList()
            }
        }) { if (helperGone) throw HelperGone() else running }

    init {
        File(root, gci(gshe)).also { it.parentFile.mkdirs() }.writeText("old save")
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun save(
        id: Int,
        at: String,
        romId: Int = 1,
        slot: String = Settings.SHARED_SLOT,
    ) = RommSave(id, "save-$id.zip", slot, at, "hash-$id", romId, LAYOUT, "dev-2")

    private inner class Source : SaveSource {
        var listed = emptyList<RommSave>()
        val asked = mutableListOf<Pair<List<Int>, String>>()
        val downloads = mutableListOf<Int>()

        override suspend fun saves(
            romIds: List<Int>,
            slot: String,
            deviceId: String,
        ): List<RommSave> {
            asked += romIds to slot
            return listed.filter { it.slot == slot }
        }

        override suspend fun states(romIds: List<Int>): List<RommState> = error("not used")

        override suspend fun downloadSave(
            id: Int,
            deviceId: String,
            into: File,
        ) {
            downloads += id
            unreachable?.let { throw it }
            into.writeText("version $id")
        }

        override suspend fun downloadState(
            id: Int,
            into: File,
        ) = error("not used")
    }

    private inner class Restorer : SaveRestorer {
        var result: RestoreResult = RestoreResult.Restored("restored", byteArrayOf(9))

        override fun restore(
            request: RestoreRequest,
            unit: File,
        ): RestoreResult {
            // As sigil does: the save on the device changes only when the restore goes through.
            if (result is RestoreResult.Restored) File(root, gci(gshe)).writeText(unit.readText())
            return result
        }
    }

    @Test
    fun listsTheSlotsVersionsNewestFirst() {
        source.listed =
            listOf(
                save(1, "2026-12-20T10:00:00"),
                save(3, "2026-12-22T10:00:00"),
                save(2, "2026-12-21T10:00:00"),
                save(4, "2026-12-23T10:00:00", romId = 2),
            )
        assertEquals(
            listOf(3, 2, 1),
            runBlocking { Versions.list(source, 1, listOf(Settings.SHARED_SLOT), "dev-1") }.map { it.id },
        )
        assertEquals(listOf(listOf(1) to Settings.SHARED_SLOT), source.asked)
    }

    @Test
    fun listsTheOldSlotToo() {
        // 0.1.0-alpha.1 backed up to the device name alone; later versions add part of the device ID.
        val settings = Settings(deviceName = "Thor")
        val slots = settings.versionSlots("0123456789abcdef")
        assertEquals(listOf("Thor (01234567)", "Thor"), slots)
        source.listed =
            listOf(
                save(1, "2026-12-20T10:00:00", slot = "Thor"),
                save(2, "2026-12-22T10:00:00", slot = "Thor (01234567)"),
                save(3, "2026-12-21T10:00:00", slot = "Other Thor"),
            )
        assertEquals(listOf(2, 1), runBlocking { Versions.list(source, 1, slots, "dev-1") }.map { it.id })
        // Two-way and nameless devices had no other slot.
        assertEquals(listOf("autosave"), settings.copy(mode = SyncMode.TWO_WAY).versionSlots("0123456789abcdef"))
        assertEquals(listOf("0123456789abcdef"), Settings().versionSlots("0123456789abcdef"))
    }

    @Test
    fun restoreKeepsASafetyCopyFirst() {
        assertEquals(
            RestoreOutcome.Restored,
            runBlocking {
                versions.restore(gshe.game.path, save(2, "2026-12-21T10:00:00"), PKG)
            },
        )
        assertEquals("version 2", File(root, gci(gshe)).readText())
        assertEquals("old save", File(safetyDir.listFiles().orEmpty().single(), gci(gshe)).readText())
    }

    private fun restoreCopy(
        over: Versions = versions,
        game: String = gshe.game.path,
    ): RestoreOutcome {
        val copy = SafetyCopies(safetyDir, { NOW }).of(gshe.game.path).last()
        return runBlocking { over.restoreCopy(game, copy, PKG) }
    }

    @Test
    fun safetyCopyRestoresTheSaveFromBefore() {
        runBlocking { versions.restore(gshe.game.path, save(2, "2026-12-21T10:00:00"), PKG) }
        running = true
        assertEquals(RestoreOutcome.EmulatorRunning, restoreCopy())
        running = false
        assertIs<RestoreOutcome.Failed>(restoreCopy(game = "/games/other.iso"))
        val elsewhere = SafetyCopies(safetyDir, { NOW }).of(gshe.game.path).last().copy(root = "/other/emulator")
        assertIs<RestoreOutcome.Failed>(runBlocking { versions.restoreCopy(gshe.game.path, elsewhere, PKG) })
        assertEquals("version 2", File(root, gci(gshe)).readText())
        assertEquals(RestoreOutcome.Restored, restoreCopy())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun restoreThatCantBeUndoneYetSaysSo() {
        runBlocking { versions.restore(gshe.game.path, save(2, "2026-12-21T10:00:00"), PKG) }
        val broken =
            object : SaveRootAccess by LocalRootAccess() {
                override suspend fun write(
                    path: String,
                    from: File,
                ) {
                    File(path).writeText("half")
                    throw java.io.IOException("no space")
                }
            }
        assertEquals(
            RestoreOutcome.Incomplete,
            restoreCopy(Versions(runner, broken, { listOf(glance) }) { false }),
        )
    }

    @Test
    fun restoreRefusedWhileTheEmulatorRuns() {
        running = true
        assertEquals(
            RestoreOutcome.EmulatorRunning,
            runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) },
        )
        assertEquals(emptyList(), source.downloads)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun gameTheEmulatorDoesntPlayIsNotRestored() {
        assertIs<RestoreOutcome.Failed>(runBlocking { versions.restore("/games/other.iso", save(2, "x"), PKG) })
        assertEquals(emptyList(), source.downloads)
    }

    @Test
    fun failedRestorePutsTheSafetyCopyBack() {
        restorer.result = RestoreResult.Refused(RestoreResult.IO, "disk full")
        assertEquals(
            RestoreOutcome.Failed("IO: disk full"),
            runBlocking {
                versions.restore(gshe.game.path, save(2, "x"), PKG)
            },
        )
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun conflictIsReportedAsAConflict() {
        restorer.result = RestoreResult.Conflict
        assertEquals(
            RestoreOutcome.Failed(
                "The save on this device changed since the last sync, so it wasn't replaced. " +
                    "Try again after the next sync.",
            ),
            runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) },
        )
    }

    @Test
    fun rommOutOfReachIsAFailedRestore() {
        unreachable = RommException.Unreachable(java.io.IOException("no route to host"))
        assertIs<RestoreOutcome.Failed>(runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) })
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun signedOutDeviceDoesntRestore() {
        settings = settings.copy(deviceId = null)
        assertEquals(
            RestoreOutcome.Failed("Sign in to RomM again."),
            runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) },
        )
        assertEquals(emptyList(), source.downloads)
    }

    @Test
    fun saveThatChangedOnTheDeviceMeanwhileIsNotRestoredOver() {
        restorer.result = RestoreResult.Conflict
        assertIs<RestoreOutcome.Failed>(runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) })
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val LAYOUT = "dolphin_standalone"
        const val NOW = 5_000L
    }

    @Test
    fun helperThatStopsAnsweringFailsTheRestore() {
        helperGone = true
        val outcome = runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) }
        assertEquals(RestoreOutcome.Failed(HelperGone.MESSAGE), outcome)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun anIoErrorWithoutAMessageSaysTheHelperStoppedAnswering() {
        val quiet = Versions(runner, LocalRootAccess(), { listOf(glance) }) { throw java.io.IOException() }
        assertEquals(
            RestoreOutcome.Failed(HelperGone.MESSAGE),
            runBlocking { quiet.restore(gshe.game.path, save(2, "x"), PKG) },
        )
    }
}
