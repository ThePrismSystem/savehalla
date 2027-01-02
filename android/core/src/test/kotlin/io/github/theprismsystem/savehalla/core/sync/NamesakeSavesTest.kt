package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.FileSaves
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** An N64 game and a hack of it: one ID, two games in RomM, and a save file for each. Sigil keeps one hash for both. */
class NamesakeSavesTest : EmulatorSyncFixture() {
    private val n64 = "org.example.n64"
    private val app =
        EmulatorDefinition(
            "n64app",
            "N64 app",
            listOf(n64),
            "libretro",
            listOf("n64"),
            mapOf("n64" to listOf("z64")),
            listOf(root.path),
            fileSaves = FileSaves(appFolder = root.path),
        )
    private val original = File(games, "Mario (USA).z64")
    private val hack = File(games, "Star Road.z64")
    private var second = 0

    private fun saveOf(rom: File) = File(games, "${rom.nameWithoutExtension}.srm")

    private val romm =
        object : SaveSource by saveSource {
            override suspend fun downloadSave(
                id: Int,
                deviceId: String,
                into: File,
            ) = into.writeText(remoteSaves.single { it.id == id }.contentHash.orEmpty())
        }

    private val sigil =
        object : SaveRestorer {
            override fun restore(
                request: RestoreRequest,
                unit: File,
            ): RestoreResult {
                val save = saveOf(File(request.collect.contentPath))
                val here = save.takeIf { it.exists() }?.readText()
                val isOther = here != null && here != request.collect.state?.decodeToString()
                if (isOther && !request.overwriteLocal) return RestoreResult.Conflict
                request.note(save.path)
                save.writeText(unit.readText())
                return RestoreResult.Restored(unit.readBytes())
            }
        }

    @BeforeTest
    fun setUpGames() {
        disc.delete()
        roms =
            listOf(original, hack)
                .mapIndexed { i, rom ->
                    rom.writeText("rom $i")
                    identities[rom.name] = GameIdentity("n64", "NSME", "NSME", "NSME", 0)
                    val md5 = FileHasher.hash(rom).md5
                    CatalogRom(i + 1, rom.nameWithoutExtension, rom.name, "n64", "NSME", emptyList(), null, setOf(md5))
                }.toMutableList()
        settings.update { it.copy(mode = SyncMode.TWO_WAY, watched = setOf(n64)) }
        whileCollecting = {
            val hash = saveOf(File(requests.last().contentPath)).readText()
            val isLast = requests.last().state?.decodeToString() == hash
            val change = if (isLast) SaveChange.UNCHANGED else SaveChange.CHANGED
            answer = CollectResult.Collected("s", hash, change, hash.encodeToByteArray())
        }
        answering = { add(it.romId, it.contentHash, it.slot) }
    }

    private fun add(
        rom: Int,
        hash: String,
        slot: String = Settings.SHARED_SLOT,
    ): RommSave {
        second++
        val at = "2027-01-02T00:00:%02d".format(second)
        return RommSave(100 + second, "s", slot, at, hash, rom, "libretro", "x").also { remoteSaves += it }
    }

    private fun run() {
        val environment =
            PullEnvironment(safetyIn(File(dir, "safety")) { now }, { now }, File(dir, "tmp"), collector = collector)
        val puller = PullRunner(romm, sigil, records, settings::read, environment)
        sync(listOf(app), forPackage = n64, twoWay = TwoWay(romm, puller) { false })
        now += 60_000
    }

    private fun syncBoth() {
        saveOf(original).writeText("original, 10 stars")
        saveOf(hack).writeText("hack, 3 stars")
        run()
        assertEquals(2, saves.size)
    }

    @Test
    fun aNewerSaveOfEachComesDownAfterTheOtherSynced() {
        syncBoth()
        add(1, "original, 70 stars")
        run()
        assertEquals("original, 70 stars", saveOf(original).readText())
        add(2, "hack, 50 stars")
        run()
        assertEquals("hack, 50 stars", saveOf(hack).readText())
        assertEquals(emptyMap(), records.read().conflicts)
        assertEquals(2, saves.size)
    }

    @Test
    fun aSaveThatOnlyHasANewDateIsNoChange() {
        syncBoth()
        add(1, "original, 70 stars")
        saveOf(original).setLastModified(1_900_000_000_000)
        run()
        assertEquals("original, 70 stars", saveOf(original).readText())
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun aSaveOfThePlayersIsStillAskedAbout() {
        syncBoth()
        add(1, "original, 70 stars")
        saveOf(original).writeText("original, 12 stars, played here")
        run()
        assertEquals("original, 12 stars, played here", saveOf(original).readText())
        assertEquals(
            listOf(original.path),
            records
                .read()
                .conflicts.keys
                .map { it.game.path },
        )
    }

    @Test
    fun aNewDeviceGetsBothSaves() {
        add(1, "original, 70 stars")
        add(2, "hack, 50 stars")
        run()
        assertEquals("original, 70 stars", saveOf(original).readText())
        assertEquals("hack, 50 stars", saveOf(hack).readText())
        assertEquals(emptyMap(), records.read().conflicts)
    }

    @Test
    fun aBackupIsNoReasonToTakeRommsSaveOnceTwoWaySyncIsOn() {
        settings.update { it.copy(mode = SyncMode.BACKUP_ONLY) }
        answering = { add(it.romId, it.contentHash, it.slot).copy(updatedAt = "2027-01-01T00:00:00") }
        saveOf(original).writeText("original, 100 stars")
        run()
        assertEquals(1, saves.size)
        add(1, "original, 2 stars")
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        run()
        assertEquals("original, 100 stars", saveOf(original).readText())
        assertEquals(
            listOf(original.path),
            records
                .read()
                .conflicts.keys
                .map { it.game.path },
        )
        assertEquals(1, saves.size)
    }

    @Test
    fun whatWasPlayedInBackUpOnlyIsAskedAboutWhenTwoWaySyncIsOnAgain() {
        saveOf(original).writeText("original, 10 stars")
        run()
        settings.update { it.copy(mode = SyncMode.BACKUP_ONLY) }
        add(1, "original, 20 stars")
        saveOf(original).writeText("original, 30 stars here")
        run()
        assertEquals("original, 30 stars here", saves.last().contentHash)
        assertTrue(saves.last().slot != Settings.SHARED_SLOT)
        settings.update { it.copy(mode = SyncMode.TWO_WAY) }
        run()
        assertEquals("original, 30 stars here", saveOf(original).readText())
        assertEquals(
            listOf(original.path),
            records
                .read()
                .conflicts.keys
                .map { it.game.path },
        )
        assertEquals(2, saves.size)
    }
}
