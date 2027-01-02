package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.dolphin
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.library.LocalGame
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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    private var problem: String? = null
    private var unreachable: RommException? = null
    private val runner =
        PullRunner(source, restorer, records, {
            settings
        }, PullEnvironment(safetyIn(safetyDir) { NOW }, { NOW }, File(dir, "tmp")))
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
                LaunchGlances(listOf(glance))
            } else {
                LaunchGlances(emptyList(), problem)
            }
        }, { listOf("GC") }) { if (helperGone) throw HelperGone() else running }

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
        var result: RestoreResult = RestoreResult.Restored(byteArrayOf(9))

        override fun restore(
            request: RestoreRequest,
            unit: File,
        ): RestoreResult {
            // A write error leaves half a save. Every other refusal comes before anything is
            // written.
            when ((result as? RestoreResult.Refused)?.why) {
                is Refusal.Io -> File(root, gci(gshe)).writeText("half")
                null -> if (result is RestoreResult.Restored) File(root, gci(gshe)).writeText(unit.readText())
                else -> Unit
            }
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
            runBlocking {
                Versions.list(
                    source,
                    1,
                    listOf(Settings.SHARED_SLOT),
                    "dev-1",
                    setOf(LAYOUT),
                )
            }.map { it.id },
        )
        assertEquals(listOf(listOf(1) to Settings.SHARED_SLOT), source.asked)
    }

    @Test
    fun listsTheOldSlotToo() {
        // 0.1.0-alpha.1 backed up to the device name alone. Later versions add part of the device
        // ID.
        val settings = Settings(deviceName = "Thor")
        val slots = settings.versionSlots("0123456789abcdef", null)
        assertEquals(listOf("Thor (01234567)", "Thor"), slots)
        // A second build of the emulator gives each its own slot. The one from before still counts.
        assertEquals(
            listOf("Thor (01234567)", "Thor (01234567) $PKG", "Thor"),
            settings.versionSlots("0123456789abcdef", PKG),
        )
        source.listed =
            listOf(
                save(1, "2026-12-20T10:00:00", slot = "Thor"),
                save(2, "2026-12-22T10:00:00", slot = "Thor (01234567)"),
                save(3, "2026-12-21T10:00:00", slot = "Other Thor"),
            )
        assertEquals(listOf(2, 1), runBlocking { Versions.list(source, 1, slots, "dev-1", null) }.map { it.id })
        // Two-way and nameless devices had no other slot.
        assertEquals(listOf("autosave"), settings.copy(mode = SyncMode.TWO_WAY).versionSlots("0123456789abcdef", PKG))
        assertEquals(listOf("0123456789abcdef"), Settings().versionSlots("0123456789abcdef", null))
    }

    @Test
    fun theVersionsOfBothModesCanBeListed() {
        val backup = Settings(deviceName = "Thor")
        val own = listOf("Thor (01234567)", "Thor (01234567) $PKG", "Thor")
        assertEquals(own + "autosave", backup.allVersionSlots("0123456789abcdef", PKG))
        val twoWay = backup.copy(mode = SyncMode.TWO_WAY)
        assertEquals(listOf("autosave") + own, twoWay.allVersionSlots("0123456789abcdef", PKG))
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
        val copy = safetyIn(safetyDir) { NOW }.of(gshe.game.path).last()
        return runBlocking { over.restoreCopy(game, copy, PKG) }
    }

    @Test
    fun safetyCopyRestoresTheSaveFromBefore() {
        runBlocking { versions.restore(gshe.game.path, save(2, "2026-12-21T10:00:00"), PKG) }
        running = true
        assertEquals(RestoreOutcome.EmulatorRunning, restoreCopy())
        running = false
        assertIs<RestoreOutcome.Failed>(restoreCopy(game = "/games/other.iso"))
        val manifest = File(safetyIn(safetyDir) { NOW }.of(gshe.game.path).last().folder, "manifest.json")
        val before = manifest.readText()
        manifest.writeText(before.replace(root.path, "/other/emulator"))
        assertIs<RestoreOutcome.Failed>(restoreCopy())
        manifest.writeText(before)
        assertEquals("version 2", File(root, gci(gshe)).readText())
        assertEquals(RestoreOutcome.Restored, restoreCopy())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    /** Restores the only copy after [change] was made to it in the player's folder. */
    private fun restoreShared(
        listed: ((SafetyCopies) -> Unit)? = null,
        change: (File) -> Unit,
    ): RestoreOutcome {
        val card = File(dir, "card").apply { mkdirs() }
        val trust = JsonFileStore(File(dir, "trust.json"), CopyTrust.serializer()) { CopyTrust() }
        val copies = safetyIn(safetyDir, SharedCopies({ card }, trust)) { NOW + SafetyCopies.SETTLED_MS }
        val puller =
            PullRunner(source, restorer, records, { settings }, PullEnvironment(copies, { NOW }, File(dir, "tmp")))
        val over = Versions(puller, LocalRootAccess(), { LaunchGlances(listOf(glance)) }, { listOf("GC") }) { running }
        runBlocking { over.restore(gshe.game.path, save(2, "2026-12-21T10:00:00"), PKG) }
        safetyDir.listFiles().orEmpty().forEach { File(it, "manifest.json").setLastModified(1) }
        val before = copies.of(gshe.game.path).single()
        listed?.invoke(copies)
        copies.moveOut(emptySet())
        val copy = copies.of(gshe.game.path).single()
        assertTrue(copy.shared)
        change(copy.folder)
        // The screen can have listed it before it moved.
        val shown = if (listed != null) before else copies.of(gshe.game.path).single()
        return runBlocking { over.restoreCopy(gshe.game.path, shown, PKG) }
    }

    @Test
    fun aBackupInThePlayersFolderRestores() {
        assertEquals(RestoreOutcome.Restored, restoreShared {})
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertFalse(File(dir, "tmp/backup").exists())
    }

    /** As after a reset, when no backup there is known. */
    @Test
    fun anUnknownBackupRestoresTheGamesOwnFiles() {
        val outcome = restoreShared { listOf("", ".bak").forEach { File(dir, "trust.json$it").delete() } }
        assertEquals(RestoreOutcome.Restored, outcome)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun aBackupThatMovedSinceItWasListedRestores() {
        val listed = mutableListOf<SafetyCopy>()
        val outcome =
            restoreShared(listed = { copies ->
                listed +=
                    copies.of(gshe.game.path).single().also { assertFalse(it.shared) }
            }) {
                assertFalse(listed.single().folder.exists())
            }
        assertEquals(RestoreOutcome.Restored, outcome)
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun aBackupThatIsGoneSaysSo() {
        assertIs<RestoreOutcome.Failed>(restoreShared(listed = {}) { it.deleteRecursively() })
        assertEquals("version 2", File(root, gci(gshe)).readText())
    }

    @Test
    fun aChangedBackupCannotWriteAnotherFile() {
        val outcome =
            restoreShared { folder ->
                val manifest = File(folder, "manifest.json")
                manifest.writeText(manifest.readText().replace(gci(gshe), "config/Dolphin.ini"))
                File(folder, gci(gshe)).copyTo(File(folder, "config/Dolphin.ini"))
            }
        assertIs<RestoreOutcome.Failed>(outcome)
        assertFalse(File(root, "config/Dolphin.ini").exists())
        assertEquals("version 2", File(root, gci(gshe)).readText())
    }

    /** The game's ID is in the name of its settings and cheats too. */
    @Test
    fun aChangedBackupCannotWriteTheGamesSettings() {
        val outcome =
            restoreShared { folder ->
                val manifest = File(folder, "manifest.json")
                manifest.writeText(manifest.readText().replace(gci(gshe), "GameSettings/GSHE01.ini"))
                File(folder, gci(gshe)).copyTo(File(folder, "GameSettings/GSHE01.ini"))
            }
        assertIs<RestoreOutcome.Failed>(outcome)
        assertFalse(File(root, "GameSettings/GSHE01.ini").exists())
    }

    @Test
    fun safetyCopyLeavesACardMadeSince() {
        runBlocking { versions.restore(gshe.game.path, save(2, "2026-12-21T10:00:00"), PKG) }
        // The player moved to a card, which holds this game and others RomM doesn't have.
        val card = "GC/MemoryCardA.USA.raw"
        File(root, card).writeText("this game and others")
        val files = mapOf(gci(gshe) to entry, card to FileEntry(card, false, 20, 1))
        val now = LaunchGlance(run, listOf(gshe), BackupPlan(emptyList(), emptyList(), mapOf(gshe.game.path to files)))
        val over = Versions(runner, LocalRootAccess(), { LaunchGlances(listOf(now)) }, { listOf("GC") }) { false }
        assertEquals(RestoreOutcome.Restored, restoreCopy(over))
        assertEquals("old save", File(root, gci(gshe)).readText())
        assertEquals("this game and others", File(root, card).readText())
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
            restoreCopy(Versions(runner, broken, { LaunchGlances(listOf(glance)) }, { listOf("GC") }) { false }),
        )
    }

    /** To play on a half-written save, as for a game without one, would be the wrong advice. */
    @Test
    fun aGameWhoseLastRestoreStoppedPartwayWaitsForIt() {
        records.update { it.copy(pendingPutBacks = mapOf(GameKey(PKG, gshe.game.path) to "/safety/1")) }
        val empty = Versions(runner, LocalRootAccess(), { LaunchGlances(emptyList()) }, { listOf("GC") }) { false }
        val restore = { path: String ->
            runBlocking { empty.restore(path, save(2, "2026-12-21T10:00:00"), PKG) }
        }
        assertEquals(RestoreOutcome.Incomplete, restore(gshe.game.path))
        assertIs<RestoreOutcome.Failed>(restore("/games/other.iso"))
    }

    /** Another emulator saves in the same file, and its restore stopped. */
    @Test
    fun aGameThatAnotherEmulatorLeftHalfRestoredWaitsToo() {
        val half = LaunchGlance(glance.run, emptyList(), glance.plan, setOf(gshe.game.path))
        val versions = Versions(runner, LocalRootAccess(), { LaunchGlances(listOf(half)) }, { listOf("GC") }) { false }
        val outcome = runBlocking { versions.restore(gshe.game.path, save(2, "2026-12-21T10:00:00"), PKG) }
        assertEquals(RestoreOutcome.Incomplete, outcome)
    }

    /** A state can be one that never synced, which the records don't know for a state. */
    @Test
    fun aBackupOfAStateLeavesTheSaveAlone() {
        val state = "StateSaves/GSHE01.s01"
        File(root, state).apply { parentFile.mkdirs() }.writeText("old state")
        val safety = safetyIn(safetyDir) { NOW }
        runBlocking {
            safety.keep(gshe.game.path, root.path, listOf(state)) { from, into -> File(from).copyTo(into) }
        }
        File(root, state).writeText("new state")
        assertEquals(RestoreOutcome.Restored, restoreCopy())
        assertEquals("old state", File(root, state).readText())
        assertEquals(false, records.read().games[GameKey(PKG, gshe.game.path)]?.putBackHere)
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
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        assertEquals(
            RestoreOutcome.Failed("IO: disk full"),
            runBlocking {
                versions.restore(gshe.game.path, save(2, "x"), PKG)
            },
        )
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    @Test
    fun aFailedRestoreIsNoErrorOfTheGame() {
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        val key = GameKey(PKG, gshe.game.path)
        val restore = { runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) } }
        restore()
        assertEquals(null, records.read().games[key])
        val before = GameRecord(1, errors = GameErrors(save = "couldn't upload"))
        records.update { it.copy(games = mapOf(key to before, GameKey(PKG, "/g/other.iso") to GameRecord(2))) }
        restore()
        assertEquals(before.errors, records.read().games[key]?.errors)
        restorer.result = RestoreResult.Refused(Refusal.PickProfile(listOf("1", "2")))
        restore()
        assertEquals(before.errors, records.read().games[key]?.errors)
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

    @Test
    fun onlyVersionsTheEmulatorCanReadAreListed() {
        source.listed =
            listOf(save(1, "2026-12-20T10:00:00"), save(2, "2026-12-21T10:00:00").copy(emulator = "gambatte"))

        fun listed(layout: String?) =
            runBlocking {
                Versions.list(
                    source,
                    1,
                    listOf(Settings.SHARED_SLOT),
                    "dev-1",
                    layout?.let(::setOf),
                )
            }.map { it.id }
        assertEquals(listOf(1), listed(LAYOUT))
        assertEquals(listOf(2), listed("gambatte"))
        assertEquals(listOf(2, 1), listed(null))
    }

    @Test
    fun aFolderThatCouldntBeReadIsWhyTheGameIsMissing() {
        problem = "SaveHalla can't read the memory card a.raw."
        val outcome = runBlocking { versions.restore(gshe.game.path, save(2, "x"), "org.other") }
        assertEquals(RestoreOutcome.Failed("SaveHalla can't read the memory card a.raw."), outcome)
    }

    @Test
    fun theEmulatorThatSyncedTheGameLastIsTheOneShown() {
        val game = gshe.game
        val here = GameRecord(1, uploadedAtMs = 5)
        val there = GameRecord(1, uploadedAtMs = 2, pulledAtMs = 9)

        fun packageFor(
            records: SyncRecords,
            of: LocalGame = game,
        ) = Versions.packageFor(of, records, listOf(dolphin), setOf(PKG))
        val both = SyncRecords(mapOf(GameKey("org.a", game.path) to here, GameKey("org.b", game.path) to there))
        assertEquals("org.b", packageFor(both))
        assertEquals("org.in", packageFor(SyncRecords(), game.copy(installedBy = "org.in")))
        assertEquals(PKG, packageFor(SyncRecords()))
        assertNull(Versions.packageFor(game, SyncRecords(), listOf(dolphin), emptySet()))
    }

    @Test
    fun theLayoutIsTheOneTheGameLastSyncedIn() {
        val ra = dolphin.copy(packages = listOf("org.ra"), perCore = true)
        val key = GameKey("org.ra", "/g/a.gba")
        val synced = SyncRecords(mapOf(key to GameRecord(1, layout = "mgba")))

        fun layout(
            pkg: String,
            records: SyncRecords = SyncRecords(),
        ) = Versions.layoutOf(pkg, "/g/a.gba", records, listOf(dolphin, ra))
        assertEquals("mgba", layout("org.ra", synced))
        // Which core plays a game RetroArch hasn't synced takes a look at its folders.
        assertNull(layout("org.ra"))
        assertEquals(LAYOUT, layout(PKG))
        assertNull(layout("org.unknown"))
    }

    @Test
    fun aProfileToPickIsWhyNothingWasRestored() {
        restorer.result = RestoreResult.Refused(Refusal.PickProfile(listOf("1", "2")))
        val outcome = runBlocking { versions.restore(gshe.game.path, save(2, "x"), PKG) }
        assertTrue("profile" in assertIs<RestoreOutcome.Failed>(outcome).message)
    }

    @Test
    fun aGameSyncedButNeverUploadedStillNamesItsEmulator() {
        val records = SyncRecords(mapOf(GameKey("org.a", gshe.game.path) to GameRecord(1)))
        assertEquals("org.a", Versions.packageFor(gshe.game, records, emptyList(), emptySet()))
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
        val quiet =
            Versions(
                runner,
                LocalRootAccess(),
                { LaunchGlances(listOf(glance)) },
                { listOf("GC") },
            ) { throw java.io.IOException() }
        assertEquals(
            RestoreOutcome.Failed(HelperGone.MESSAGE),
            runBlocking { quiet.restore(gshe.game.path, save(2, "x"), PKG) },
        )
    }
}
