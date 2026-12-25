package io.github.theprismsystem.savehalla.core.sync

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
    private val copies = SafetyCopies(dir, { now })

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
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
        now += 10 * DAY_MS
        val recent = assertNotNull(keep("a.gci"))
        File(dir, "not-a-copy").mkdirs()
        now = MADE + 30 * DAY_MS
        copies.prune()
        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(File(dir, "not-a-copy").exists())
    }

    @Test
    fun copyAStoppedRestoreNeedsIsNotPruned() {
        now = MADE
        val pending = assertNotNull(keep("a.gci"))
        now += 60 * DAY_MS
        copies.prune(setOf(pending.path))
        assertTrue(pending.exists())
        copies.prune()
        assertFalse(pending.exists())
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
        assertEquals(listOf(MADE, MADE), copies.of("/g/gshe.iso").map { it.atMs })
        now += 30 * DAY_MS
        copies.prune()
        assertEquals(emptyList(), copies.of("/g/gshe.iso"))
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
        const val DAY_MS = 24 * 60 * 60 * 1_000L

        /** A time a clock that is set could show. */
        const val MADE = SafetyCopies.EARLIEST + 5 * DAY_MS
    }
}
