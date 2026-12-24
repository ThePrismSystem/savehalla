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
        runBlocking { copies.putBack(kept) { path, from -> written += path to from.readText() } }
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
        val old = assertNotNull(keep("a.gci"))
        now += 10 * DAY_MS
        val recent = assertNotNull(keep("a.gci"))
        File(dir, "not-a-copy").mkdirs()
        now = 1_000L + 30 * DAY_MS
        copies.prune()
        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(File(dir, "not-a-copy").exists())
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1_000L
    }
}
