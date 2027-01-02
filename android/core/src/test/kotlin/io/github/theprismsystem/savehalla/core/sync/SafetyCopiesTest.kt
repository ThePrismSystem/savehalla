package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SafetyCopiesTest {
    private val dir: File = Files.createTempDirectory("safety").toFile()
    private var now = 1_000L
    private var up = 0L
    private var boot = 1
    private val agesFile = File(dir.parentFile, "${dir.name}-ages.json")
    private val ages = CopyAges(JsonFileStore(agesFile, AgeNotes.serializer()) { AgeNotes() }) { Uptime(boot, up) }
    private val copies = SafetyCopies(dir, { now }, ages)

    /** Real time passes, and the clock runs with it. */
    private fun pass(days: Int) {
        now += days * DAY_MS
        up += days * DAY_MS
    }

    /** The device is off for [days], and then starts again. */
    private fun off(days: Int) {
        now += days * DAY_MS
        up = 0
        boot++
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
        listOf("", ".bak", ".tmp").forEach { File(agesFile.path + it).deleteRecursively() }
    }

    private fun keep(vararg paths: String): File? =
        runBlocking {
            copies.keep("/g/gshe.iso", "/root", paths.toList()) { path, into -> into.writeText("copy of $path") }
        }

    @Test
    fun copiesFilesWithTheirPaths() {
        val kept = assertNotNull(keep("GC/USA/a.gci", "StateSaves/GSHE01.s01"))
        assertEquals("copy of /root/GC/USA/a.gci", File(kept, "GC/USA/a.gci").readText())
        assertEquals("copy of /root/StateSaves/GSHE01.s01", File(kept, "StateSaves/GSHE01.s01").readText())
        assertTrue(kept.name.startsWith("1000-"), kept.name)
    }

    @Test
    fun folderThatCantBeMadeThrows() {
        // The safety folder's place is taken by a file, as a full or read-only card can leave it unmakeable.
        dir.deleteRecursively()
        dir.writeText("not a folder")
        try {
            assertFailsWith<IOException> { keep("GC/USA/a.gci") }
        } finally {
            dir.delete()
        }
    }

    @Test
    fun sameGameTwiceInOneMomentGetsTwoFolders() {
        val first = assertNotNull(keep("GC/USA/a.gci"))
        val second = assertNotNull(keep("GC/USA/a.gci"))
        assertEquals(first.name + "-2", second.name)
    }

    @Test
    fun nothingToCopyIsNull() {
        assertNull(keep())
        assertEquals(emptyList(), dir.listFiles().orEmpty().toList())
    }

    @Test
    fun putBackWritesEachFileWhereItWas() {
        val kept = assertNotNull(keep("GC/USA/a.gci", "b.sav"))
        val written = mutableListOf<Pair<String, String>>()
        runBlocking { KeptCopy(kept).putBack { path, from -> written += path to from.readText() } }
        assertEquals(
            listOf("/root/GC/USA/a.gci" to "copy of /root/GC/USA/a.gci", "/root/b.sav" to "copy of /root/b.sav"),
            written,
        )
    }

    @Test
    fun twoCopiesInOneMillisecondAreKeptApart() {
        assertNotEquals(keep("a.gci"), keep("a.gci"))
    }

    @Test
    fun prunesAfterThirtyDays() {
        now = MADE
        val old = assertNotNull(keep("a.gci"))
        copies.prune()
        pass(days = 10)
        val recent = assertNotNull(keep("a.gci"))
        File(dir, "not-a-copy").mkdirs()
        copies.prune()
        pass(days = 19)
        copies.prune()
        assertTrue(old.exists())
        pass(days = 1)
        copies.prune()
        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(File(dir, "not-a-copy").exists())
    }

    @Test
    fun copyAStoppedRestoreNeedsIsNotPruned() {
        now = MADE
        val pending = assertNotNull(keep("a.gci"))
        copies.prune()
        pass(days = 60)
        copies.prune(setOf(pending.path))
        assertTrue(pending.exists())
        copies.prune()
        assertFalse(pending.exists())
    }

    /** The sync of another emulator has read the clock and what waits, and then this copy is made. */
    @Test
    fun theCopyOfARestoreThatJustBeganKeepsItsPlace() {
        now = MADE
        var made: File? = null
        val clock = {
            val read = now++
            if (made == null) made = keep("a.gci")
            read
        }
        SafetyCopies(dir, clock, ages).prune()
        assertTrue(assertNotNull(made).exists())
    }

    @Test
    fun copiesMadeWithAWrongClockAgeFromWhenItIsRight() {
        // The device started at 1970, and another copy was made while its clock ran ahead.
        assertNotNull(keep("a.gci"))
        copies.prune()
        now = MADE + 400 * DAY_MS
        assertNotNull(keep("b.gci"))
        now = MADE
        copies.prune()
        now += HOUR_MS
        up += HOUR_MS
        copies.prune()
        assertEquals(listOf(MADE, MADE), copies.of("/g/gshe.iso").map { it.atMs })
        pass(days = 30)
        copies.prune()
        assertEquals(emptyList(), copies.of("/g/gshe.iso"))
    }

    @Test
    fun aClockSetAheadDeletesNothingHoweverOftenItIs() {
        now = MADE
        val kept = assertNotNull(keep("a.gci"))
        copies.prune()
        repeat(40) {
            now += 400 * DAY_MS
            repeat(3) { copies.prune() }
            now -= 400 * DAY_MS
            copies.prune()
        }
        // A little each time, with the clock never back in between.
        repeat(40) {
            now += DAY_MS
            copies.prune()
        }
        assertTrue(kept.exists())
    }

    @Test
    fun aClockSetAheadAndBackAcrossRestartsDeletesNothing() {
        now = MADE
        val kept = assertNotNull(keep("a.gci"))
        copies.prune()
        repeat(40) {
            off(days = 400)
            copies.prune()
            off(days = -400)
            copies.prune()
        }
        assertTrue(kept.exists())
    }

    @Test
    fun aCopyStillGoesOnceTheClockIsRightAgain() {
        now = MADE
        val kept = assertNotNull(keep("a.gci"))
        now += 400 * DAY_MS
        copies.prune()
        now = MADE
        pass(days = 30)
        copies.prune()
        assertFalse(kept.exists())
    }

    /** A clock that is behind, as after a flat battery, renames no copy to a time before SaveHalla. */
    @Test
    fun aClockBeforeSaveHallaChangesNoName() {
        now = MADE
        val kept = assertNotNull(keep("a.gci"))
        now = 1_000
        copies.prune()
        assertTrue(kept.exists())
    }

    @Test
    fun theTimeTheDeviceIsOffCountsForADayAtMost() {
        now = MADE
        val kept = assertNotNull(keep("a.gci"))
        copies.prune()
        repeat(29) {
            off(days = 5)
            copies.prune()
        }
        assertTrue(kept.exists())
        off(days = 1)
        copies.prune()
        assertFalse(kept.exists())
    }

    @Test
    fun aRestartThatTheSystemDoesNotCountIsSeenByTheUptime() {
        now = MADE
        val kept = assertNotNull(keep("a.gci"))
        up = 90 * DAY_MS
        copies.prune()
        up = 30 * DAY_MS
        copies.prune()
        assertFalse(kept.exists())
    }

    @Test
    fun aFullDiskStopsNoPrune() {
        now = MADE
        val kept = assertNotNull(keep("a.gci"))
        copies.prune()
        // No note can be written while a folder is in the way of it.
        File(agesFile.path + ".tmp/in the way").mkdirs()
        pass(days = 29)
        copies.prune()
        assertTrue(kept.exists())
        pass(days = 1)
        copies.prune()
        assertFalse(kept.exists())
    }

    /** The clock can be set back for a game, and the copies must still show which one is the newest. */
    @Test
    fun aClockSetBackKeepsTheOrderOfTheCopies() {
        now = MADE + 100 * DAY_MS
        val older = assertNotNull(keep("older.gci"))
        copies.prune()
        pass(days = 2)
        assertNotNull(keep("newer.gci"))
        copies.prune()
        now = MADE
        copies.prune()
        assertEquals(listOf("newer.gci", "older.gci"), copies.of("/g/gshe.iso").flatMap { it.paths })
        assertFalse(older.exists())
        pass(days = 28)
        copies.prune()
        assertEquals(listOf("newer.gci"), copies.of("/g/gshe.iso").flatMap { it.paths })
    }

    /** A newer version can add a field, and another app can't make a backup unreadable with one. */
    @Test
    fun aManifestWithAnUnknownFieldStillReads() {
        val manifest = File(assertNotNull(keep("a.gci")), "manifest.json")
        manifest.writeText(manifest.readText().replaceFirst("{", """{"later":1,"""))
        assertEquals(1, copies.of("/g/gshe.iso").size)
    }

    @Test
    fun listsAGamesWholeCopiesNewestFirst() {
        keep("a.gci")
        now = 2_000L
        keep("a.gci", "b.gci")
        now = 3_000L
        File(assertNotNull(keep("a.gci")), "a.gci").delete()
        runBlocking { copies.open("/g/gshe.iso", "/root", emptyList()) { _, _ -> } }
        runBlocking { copies.keep("/g/other.iso", "/root", listOf("a.gci")) { _, into -> into.writeText("other") } }
        assertEquals(
            listOf(2_000L to listOf("a.gci", "b.gci"), 1_000L to listOf("a.gci")),
            copies.of("/g/gshe.iso").map { it.atMs to it.paths },
        )
    }

    @Test
    fun copyThatFailsLeavesNoFolder() {
        assertFailsWith<IOException> {
            runBlocking {
                copies.keep("/g/gshe.iso", "/root", listOf("a.gci")) { _, _ -> throw IOException("unreadable") }
            }
        }
        assertEquals(emptyList(), dir.listFiles().orEmpty().toList())
    }

    private companion object {
        const val HOUR_MS = 60 * 60 * 1_000L
        const val DAY_MS = 24 * HOUR_MS

        /** A time a clock that is set could show. */
        const val MADE = SafetyCopies.EARLIEST + 5 * DAY_MS
    }
}
