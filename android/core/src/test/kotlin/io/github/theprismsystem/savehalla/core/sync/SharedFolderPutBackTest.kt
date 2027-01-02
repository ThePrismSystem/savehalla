package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Two builds of an emulator save in one folder, and the restore of one of them stopped halfway. */
class SharedFolderPutBackTest : EmulatorSyncFixture() {
    private val twin = "com.joeyos.dolphinemu"
    private val both = listOf(dolphin.copy(packages = listOf(pkg, twin)))

    private fun isTwoWay(on: Boolean) =
        settings.update {
            it.copy(watched = setOf(pkg, twin), mode = if (on) SyncMode.TWO_WAY else SyncMode.BACKUP_ONLY)
        }

    private fun remote(hash: String) =
        listOf(RommSave(9, "save.gci", "autosave", "2027-01-01T10:00:00Z", hash, 7, "dolphin_standalone", null))

    /** The twin's restore of the save stopped. It went by [path] to the file. */
    private fun twinStops(
        path: String = "${root.path}/$gci",
        from: String = root.path,
        notesPlaces: Boolean = true,
    ): File {
        write(gci, "before the restore")
        val real = File(root, gci)
        val kept =
            runBlocking {
                safetyIn(File(dir, "safety")) { now }
                    .open(disc.path, from, listOf(path.removePrefix("$from/"))) { _, into -> real.copyTo(into) }
            }
        if (notesPlaces) CopyPlaces(kept.folder).note(mapOf(path to real.path))
        kept.noteWrite(path, added = false)
        write(gci, "half written")
        records.update { it.copy(pendingPutBacks = mapOf(GameKey(twin, disc.path) to kept.folder.path)) }
        return kept.folder
    }

    private fun putBackOfTwin(access: SaveRootAccess = this.access) =
        runBlocking { WaitingPutBacks(stores, both).putBack(twin, access, twoWay()) }

    private fun sent() = saves.map { it.contentHash }

    @Test
    fun aBackupDoesNotSendWhatTheOtherBuildLeftHalfWritten() {
        isTwoWay(false)
        twinStops()
        sync(both, twoWay = twoWay())
        assertEquals(emptyList(), sent())
        putBackOfTwin()
        sync(both, twoWay = twoWay())
        assertEquals(1, sent().size)
        assertEquals("before the restore", File(root, gci).readText())
    }

    /** As settings of the other build can lead to the folder. */
    @Test
    fun theFileCountsHoweverTheOtherBuildGetsToIt() {
        isTwoWay(true)
        twinStops(path = "/twin/GC/USA/Card A/save.gci", from = "/twin")
        sync(both, twoWay = twoWay())
        assertEquals(emptyList(), sent())
    }

    @Test
    fun aCopyOfAnEarlierVersionCountsByItsOwnPath() {
        isTwoWay(true)
        twinStops(notesPlaces = false)
        sync(both, twoWay = twoWay())
        assertEquals(emptyList(), sent())
    }

    private fun holds(hash: String) {
        answer = CollectResult.Collected("save.gci", hash, SaveChange.CHANGED, byteArrayOf(1))
    }

    /** The app was killed after the last write, before the twin noted the save. */
    @Test
    fun theSaveThatGoesBackDoesNotGoUpOverTheNewerOne() {
        isTwoWay(true)
        val old = GameRecord(7, contentHash = "old", slot = "autosave", layout = "dolphin_standalone")
        records.update { it.copy(games = mapOf(GameKey(pkg, disc.path) to old, GameKey(twin, disc.path) to old)) }
        remoteSaves = remote("new")
        twinStops()
        write(gci, "new from RomM")
        holds("new")
        sync(both, twoWay = twoWay())
        assertEquals("old", records.read().games[GameKey(pkg, disc.path)]?.contentHash)
        putBackOfTwin()
        holds("old")
        sync(both, twoWay = twoWay())
        assertEquals(emptyList(), sent())
        assertEquals("before the restore", File(root, gci).readText())
    }

    @Test
    fun aLookLeavesTheGameOutAndSaysWhy() {
        isTwoWay(true)
        write(gci)
        sync(both, twoWay = twoWay())
        twinStops()
        val glances = runBlocking { glanceSync(both).glance(pkg, access) }
        assertEquals(emptyList(), glances.seen.flatMap { it.targets })
        assertTrue(glances.isHalfRestored(disc.path))
        putBackOfTwin()
        assertTrue(!runBlocking { glanceSync(both).glance(pkg, access) }.isHalfRestored(disc.path))
    }

    /** The player removed the twin, and its settings that named the folder went with it. */
    @Test
    fun theSaveOfARemovedEmulatorStillGoesBack() {
        isTwoWay(true)
        twinStops(path = "/twin/GC/USA/Card A/save.gci", from = "/twin")
        val removed = listOf(dolphin.copy(packages = listOf(twin), saveRoot = listOf("$dir/gone")))
        val waiting = WaitingPutBacks(stores, removed)
        running = true
        assertNull(runBlocking { waiting.putBack(twin, access, twoWay()) })
        assertEquals("half written", File(root, gci).readText())
        running = false
        assertNull(runBlocking { waiting.putBack(twin, access, twoWay()) })
        assertEquals("before the restore", File(root, gci).readText())
        assertEquals(emptyMap(), records.read().pendingPutBacks)
    }

    @Test
    fun theSaveGoesBackThoughTheLastFolderIsGone() {
        isTwoWay(true)
        records.update { it.copy(saveRoots = mapOf(twin to "$dir/gone")) }
        twinStops()
        val removed = listOf(dolphin.copy(packages = listOf(twin), saveRoot = listOf("$dir/gone")))
        assertFailsWith<IOException> {
            runBlocking { WaitingPutBacks(stores, removed).putBack(twin, access, twoWay()) }
        }
        assertEquals("before the restore", File(root, gci).readText())
    }

    /** A folder of the removed app itself is gone with it, and one that Android made anew is not to get old saves. */
    @Test
    fun aSaveInTheFolderOfARemovedAppWaits() {
        isTwoWay(true)
        val kept = twinStops()
        val places = File(kept, "places.txt")
        val inApp = places.readText().replace(root.path, "/storage/emulated/0/Android/data/$twin")
        places.writeText(inApp)
        runBlocking { WaitingPutBacks(stores, emptyList()).putBack(twin, access, twoWay()) }
        assertEquals(1, records.read().pendingPutBacks.size)
        places.writeText("")
        runBlocking { WaitingPutBacks(stores, emptyList()).putBack(twin, access, twoWay()) }
        assertEquals(1, records.read().pendingPutBacks.size)
    }

    @Test
    fun aDamagedCopyOfARemovedEmulatorIsWaitedForNoLonger() {
        isTwoWay(true)
        val kept = twinStops()
        File(kept, gci).delete()
        runBlocking { WaitingPutBacks(stores, emptyList()).putBack(twin, access, twoWay()) }
        assertEquals(emptyMap(), records.read().pendingPutBacks)
    }
}
