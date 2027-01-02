package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.CollectResult
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SaveChange
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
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
        remoteSaves =
            remote("old").map { it.copy(id = 8, updatedAt = "2027-01-01T09:00:00Z") } +
            remote("new").map { it.copy(madeFrom = 8) }
        twinStops()
        write(gci, "new from RomM")
        holds("new")
        sync(both, twoWay = twoWay())
        assertEquals("old", records.read().games[GameKey(pkg, disc.path)]?.contentHash)
        putBackOfTwin()
        assertEquals("before the restore", File(root, gci).readText())
        holds("old")
        sync(both, twoWay = twoWay())
        assertEquals(emptyList(), sent())
        assertEquals(emptyMap(), records.read().conflicts)
        // The save that went back is the one last synced, so the newer one comes down.
        assertEquals("restored", File(root, gci).readText())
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

    private val own get() = GameKey(pkg, disc.path)
    private val removed = listOf(dolphin.copy(packages = listOf(twin), saveRoot = listOf("$dir/gone")))

    private fun told() = assertIs<SyncResult.Ran>(sync(both, twoWay = twoWay())).fallback.orEmpty()

    private fun putBackOfRemoved(isRemoved: Boolean = true) =
        runBlocking { WaitingPutBacks(stores, emptyList()).putBack(twin, access, twoWay(), isRemoved = isRemoved) }

    /** An earlier version didn't hold this emulator back, so it noted the new save as synced. */
    private fun syncedByBoth(folderOfTwin: String = root.path) {
        isTwoWay(true)
        val new = GameRecord(7, contentHash = "new", slot = "autosave", layout = "dolphin_standalone", pulledSaveId = 9)
        records.update {
            it.copy(
                games = mapOf(own to new, GameKey(twin, disc.path) to new.copy(contentHash = "old")),
                saveRoots = mapOf(pkg to root.path, twin to folderOfTwin),
            )
        }
        remoteSaves = remote("new")
    }

    @Test
    fun afterAnEarlierVersionTheOldSaveDoesNotGoUpFromTheOtherBuild() {
        syncedByBoth()
        twinStops(notesPlaces = false)
        putBackOfTwin()
        assertEquals("before the restore", File(root, gci).readText())
        assertNull(records.read().games[own]?.contentHash)
        holds("old")
        sync(both, twoWay = twoWay())
        assertEquals(emptyList(), sent())
    }

    @Test
    fun theSaveOfAnEmulatorWithAFolderOfItsOwnStaysSynced() {
        syncedByBoth()
        val apart = File(dir, "apart").path
        records.update { it.copy(saveRoots = mapOf(pkg to apart, twin to root.path)) }
        twinStops(notesPlaces = false)
        putBackOfTwin()
        assertEquals("new", records.read().games[own]?.contentHash)
        assertEquals(9, records.read().games[own]?.pulledSaveId)
    }

    @Test
    fun aCopyWithPlacesKeepsWhatTheOtherBuildSynced() {
        syncedByBoth()
        twinStops()
        putBackOfTwin()
        assertEquals("new", records.read().games[own]?.contentHash)
    }

    @Test
    fun whatALostCopyLeavesIsNotTakenForTheSyncedSave() {
        syncedByBoth()
        File(twinStops(), gci).delete()
        putBackOfTwin()
        assertEquals(emptyMap(), records.read().pendingPutBacks)
        assertNull(records.read().games[own]?.contentHash)
    }

    @Test
    fun theRunNamesTheGameAndTheEmulatorItWaitsFor() {
        isTwoWay(false)
        twinStops()
        val note = told()
        assertContains(note, "doesn't sync ${stemOf(disc.path)} yet")
        assertContains(note, "in Dolphin stopped partway")
        putBackOfTwin()
        assertEquals("", told())
    }

    @Test
    fun theRunSaysWhyTheSaveCannotGoBack() {
        isTwoWay(false)
        twinStops()
        val stuck =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ): Unit = throw IOException("no space left")
            }
        putBackOfTwin(stuck)
        assertContains(told(), "(no space left)")
        putBackOfTwin()
        assertEquals(emptyMap(), records.read().putBackTrouble)
        assertEquals("", told())
    }

    @Test
    fun anUnknownEmulatorIsNamedByItsPackage() {
        isTwoWay(false)
        twinStops()
        val ran = sync(listOf(dolphin.copy(packages = listOf(pkg))), twoWay = twoWay())
        assertContains(assertIs<SyncResult.Ran>(ran).fallback.orEmpty(), "in $twin stopped partway")
    }

    /** An earlier version didn't note where the files were, and nothing else tells. */
    @Test
    fun aRemovedEmulatorIsNotWaitedForForGood() {
        isTwoWay(false)
        records.update { it.copy(saveRoots = mapOf(pkg to root.path, twin to root.path)) }
        val kept = twinStops(notesPlaces = false)
        putBackOfRemoved(isRemoved = false)
        assertContains(told(), "can't find the save folder")
        assertEquals(emptyList(), sent())
        putBackOfRemoved()
        assertEquals(emptyMap(), records.read().pendingPutBacks)
        assertEquals("half written", File(root, gci).readText())
        assertTrue(kept.isDirectory)
        assertContains(told(), "its emulator was no longer on this device")
        assertEquals(1, sent().size)
        assertEquals("", told())
    }

    @Test
    fun theReasonTheFolderIsNotFoundIsTold() {
        isTwoWay(false)
        records.update { it.copy(saveRoots = mapOf(twin to "$dir/gone")) }
        twinStops(notesPlaces = false)
        assertFailsWith<IOException> {
            runBlocking { WaitingPutBacks(stores, removed).putBack(twin, access, twoWay()) }
        }
        val why = records.read().putBackTrouble[GameKey(twin, disc.path)]
        assertTrue(!why.isNullOrEmpty())
        assertContains(told(), "($why)")
    }

    @Test
    fun aRemovedEmulatorWithItsSdCardOutIsStillWaitedFor() {
        isTwoWay(true)
        twinStops(path = "/storage/1234-ABCD/$gci", from = "/storage/1234-ABCD", notesPlaces = false)
        putBackOfRemoved()
        assertEquals(1, records.read().pendingPutBacks.size)
    }
}
