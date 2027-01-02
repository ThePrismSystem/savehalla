package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.settings.Settings
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LibraryScansTest : EmulatorSyncFixture() {
    /** Each emulator has its own sync, and all start at once after the setup. */
    @Test
    fun aSyncWaitsForTheScanOfAnotherAndUsesIt() = scansOnce()

    /** Such as an SD card that is out. The next sync scans again, but not each of those that waited. */
    @Test
    fun aScanThatCouldNotReadAFolderIsSharedToo() {
        settings.update { it.copy(gameFolders = it.gameFolders + File(dir, "out").path) }
        scansOnce()
        assertEquals(0, stores.times.read().libraryMs)
        onClock = {}
        sync()
        assertEquals(2, library.read().games.size)
    }

    private fun scansOnce() {
        write(gci)
        // With a list of RomM's games there, a sync looks at the clock only to scan.
        catalogStore.write(CatalogCache(wanted = dolphin.platforms.toSet()))
        val scanning = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        val looks = AtomicInteger()
        onClock = {
            if (looks.incrementAndGet() == 1) {
                scanning.countDown()
                goOn.await(WAIT_S, TimeUnit.SECONDS)
            } else {
                // A second scan would list this one.
                File(games, "late.iso").writeText("late")
            }
        }
        val first = thread { sync() }
        assertTrue(scanning.await(WAIT_S, TimeUnit.SECONDS))
        val second = thread { sync() }
        second.join(LONG_ENOUGH_MS)
        assertEquals(1, looks.get())
        goOn.countDown()
        first.join()
        second.join()
        assertEquals(2, looks.get())
        assertEquals(listOf(disc.path), library.read().games.map { it.path })
    }

    private companion object {
        const val START = 1_790_000_000_000L
        const val WAIT_S = 10L
        const val LONG_ENOUGH_MS = 300L
    }

    private fun names() = library.read().games.map { File(it.path).name }

    private fun isoPath(folder: File) = write("Config/Dolphin.ini", "[General]\nISOPath0 = ${folder.path}/\n")

    @Test
    fun aFolderInsideOneAlreadyScannedAsksForNoScan() {
        val inside = File(games, "gc").apply { mkdirs() }
        sync()
        isoPath(inside)
        File(inside, "late.iso").writeText("late")
        sync(listOf(withFolders))
        assertEquals(mapOf(pkg to listOf("${inside.path}/")), settings.read().emulatorFolders)
        assertEquals(listOf(disc.name), names())
        now += DAY
        sync(listOf(withFolders))
        assertEquals(setOf(disc.name, "late.iso"), names().toSet())
    }

    @Test
    fun aNewFolderIsScannedAlone() {
        sync()
        val more = File(dir, "more").apply { mkdirs() }
        File(more, "new.iso").writeText("new")
        File(games, "late.iso").writeText("late")
        isoPath(more)
        sync(listOf(withFolders))
        assertEquals(setOf(disc.name, "new.iso"), names().toSet())
        assertEquals(setOf(games.path, more.path), library.read().folders)
        // Once the settings name it no more, its games go.
        write("Config/Dolphin.ini", "[General]\n")
        sync(listOf(withFolders))
        assertEquals(setOf(disc.name, "late.iso"), names().toSet())
    }

    @Test
    fun aNewFolderThatCannotBeReadIsTriedAgain() {
        sync()
        val out = File(dir, "out")
        isoPath(out)
        sync(listOf(withFolders))
        assertEquals(0, stores.times.read().libraryMs)
        out.mkdirs()
        File(out, "new.iso").writeText("new")
        sync(listOf(withFolders))
        assertEquals(setOf(disc.name, "new.iso"), names().toSet())
        assertEquals(now, stores.times.read().libraryMs)
    }

    /** With an SD card out, each sync scans again. It doesn't open the same files each time. */
    @Test
    fun aFileWithoutAnIdIsOpenedOnceADay() {
        identities.clear()
        settings.update { it.copy(gameFolders = it.gameFolders + File(dir, "out").path) }
        write(gci)
        repeat(3) { sync() }
        assertEquals(1, opened.size)
        now += DAY
        sync()
        assertEquals(2, opened.size)
        GameFolders(settings, stores.times).lookAgain()
        sync()
        assertEquals(3, opened.size)
    }

    /** As after a game that needed another date. Until the real date passed it, no new game was found. */
    @Test
    fun aClockThatWasAheadDoesNotHoldTheScanBack() {
        identities.clear()
        write(gci)
        now += 30 * DAY
        sync()
        now -= 30 * DAY
        File(games, "late.iso").writeText("late")
        val before = opened.size
        sync()
        assertEquals(setOf(disc.name, "late.iso"), names().toSet())
        assertTrue(opened.size > before)
        assertEquals(now, stores.times.read().libraryMs)
        assertEquals(now, stores.times.read().retriedMs)
    }

    @Test
    fun aTimeIsOverOnceItsLimitPassedOrWhenItIsFarAhead() {
        assertFalse(START.isOver(DAY, START))
        assertFalse(START.isOver(DAY, START + DAY - 1))
        assertTrue(START.isOver(DAY, START + DAY))
        // Another sync ended its look since this one read the clock.
        assertFalse(START.isOver(DAY, START - 1))
        assertTrue(START.isOver(DAY, START - DAY))
        assertTrue(START.isOver(0, START))
    }

    @Test
    fun hiddenAndPrivateFoldersAreScannedOnTheirOwn() {
        val all = { folders: List<String> -> Settings(gameFolders = folders).scanFolders() }
        assertEquals(setOf("/s"), all(listOf("/s", "/s/roms/", "/s/roms/gc")))
        assertEquals(setOf("/s", "/s/.hidden/roms"), all(listOf("/s", "/s/.hidden/roms")))
        assertEquals(setOf("/s", "/s/Android/data/app"), all(listOf("/s", "/s/Android/data/app")))
        assertEquals(setOf("/s/Android/data/app"), all(listOf("/s/Android/data/app", "/s/Android/data/app/roms")))
        assertEquals(setOf("/s/roms", "/s/roms2"), all(listOf("/s/roms", "/s/roms2")))
    }

    /** The scan of a folder passes over the hidden ones in it, so what is known of those stays. */
    @Test
    fun aNewFolderAboveAHiddenOneKeepsItsGames() {
        val hidden = File(dir, "all/.hidden").apply { mkdirs() }
        File(hidden, "secret.iso").writeText("secret")
        settings.update { it.copy(gameFolders = it.gameFolders + hidden.path) }
        sync()
        File(dir, "all/open.iso").writeText("open")
        isoPath(File(dir, "all"))
        sync(listOf(withFolders))
        assertEquals(setOf(disc.name, "secret.iso", "open.iso"), names().toSet())
    }

    /** RomM's list is read beside the scan, and its failure doesn't cost what the scan found. */
    @Test
    fun theScanCountsWhenRommIsDown() {
        write(gci)
        catalogFailure = RommException.Unreachable(IOException("down"))
        assertFailsWith<RommException.Unreachable> { sync() }
        assertEquals(listOf(disc.name), names())
        File(games, "late.iso").writeText("late")
        catalogFailure = null
        assertIs<BackupOutcome.Done>(assertIs<SyncResult.Ran>(sync()).outcome)
        assertEquals(listOf(disc.name), names())
    }

    /** Android has links to its shared storage, and an app can store a path through one. */
    @Test
    fun oneFolderWithTwoNamesIsScannedOnce() {
        val all = { folders: List<String> -> Settings(gameFolders = folders).scanFolders() }
        val real = "/storage/emulated/0"
        assertEquals(setOf("$real/roms"), all(listOf("$real/roms", "/sdcard/roms", "/storage/self/primary/roms/gc")))
        // The games keep the paths that the records have.
        assertEquals(setOf(real), all(listOf("/mnt/sdcard", "$real/roms")))
        assertEquals(setOf("$real/roms"), all(listOf("/sdcard/roms", "$real/roms")))
        assertEquals(setOf("/sdcard/roms"), all(listOf("/sdcard/roms", "/mnt/sdcard/roms/gc")))
        assertEquals(setOf("/sdcard2/roms", "$real/roms"), all(listOf("/sdcard2/roms", "$real/roms")))
    }
}
