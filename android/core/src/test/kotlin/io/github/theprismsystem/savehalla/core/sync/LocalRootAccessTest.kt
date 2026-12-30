package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperRequestHandler
import io.github.theprismsystem.savehalla.core.helper.RecordingChannel
import io.github.theprismsystem.savehalla.core.helper.settle
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalRootAccessTest {
    private val root = Files.createTempDirectory("local-root").toFile()
    private val access = LocalRootAccess()

    private fun file(
        path: String,
        text: String,
    ): File =
        File(root, path).apply {
            parentFile.mkdirs()
            writeText(text)
            setLastModified(MTIME)
        }

    @Test
    fun failedWriteLeavesNoPart() {
        val failing = LocalRootAccess { _, _, _ -> throw IOException("no space") }
        val target = File(root, "save.srm").apply { writeText("old") }
        val from = File(root, "new").apply { writeText("new") }
        assertFailsWith<IOException> { runBlocking { failing.write(target.path, from) } }
        assertEquals("old", target.readText())
        assertEquals(setOf("save.srm", "new"), root.list().orEmpty().toSet())
    }

    @Test
    fun partLeftByAKilledWriteIsNotListed() {
        File(root, "save.srm").writeText("save")
        File(root, "save.srm.savehalla-part").writeText("sa")
        val walked = runBlocking { LocalRootAccess().walk(root.path, 1) }
        assertEquals(listOf("save.srm"), walked?.entries?.map { it.path })
    }

    @Test
    fun existsForFilesAndFolders() =
        runTest {
            file("GC/USA/Card A/01-GZLE-Luigi.gci", "save")
            assertTrue(access.exists("${root.path}/GC/USA/Card A"))
            assertTrue(access.exists("${root.path}/GC/USA/Card A/01-GZLE-Luigi.gci"))
            assertFalse(access.exists("${root.path}/GC/EUR"))
        }

    @Test
    fun aFolderItCantLookIntoThrows() =
        runTest {
            val locked = File(root, "locked").apply { mkdirs() }
            file("locked/Config/emu.ini", "[Saves]")
            locked.setExecutable(false)
            try {
                assertFailsWith<IOException> { access.exists("${locked.path}/Config") }
                assertFailsWith<IOException> { access.readText("${locked.path}/Config/emu.ini") }
                assertFailsWith<IOException> { access.walk("${locked.path}/Config", 2) }
            } finally {
                locked.setExecutable(true)
            }
        }

    @Test
    fun readsTextAndGivesNullForAFolderOrMissingFile() =
        runTest {
            file("Config/Dolphin.ini", "[Core]\nSlotA = 8\n")
            assertEquals("[Core]\nSlotA = 8\n", access.readText("${root.path}/Config/Dolphin.ini"))
            assertNull(access.readText("${root.path}/Config"))
            assertNull(access.readText("${root.path}/Config/GFX.ini"))
        }

    @Test
    fun textTooLargeToReadThrows() =
        runTest {
            val big = file("Config/huge.ini", "")
            big.writeBytes(ByteArray(HelperRequestHandler.MAX_TEXT + 1))
            assertFailsWith<FileTooLarge> { access.readText(big.path) }
        }

    @Test
    fun walkListsEntriesRelativeToTheRoot() =
        runTest {
            file("GC/USA/Card A/01-GZLE-Luigi.gci", "save")
            val entries = requireNotNull(access.walk("${root.path}/GC", 4)).entries.sortedBy { it.path }
            assertEquals(
                listOf(
                    FileEntry("USA", true, entries[0].size, entries[0].mtimeMs),
                    FileEntry("USA/Card A", true, entries[1].size, entries[1].mtimeMs),
                    FileEntry("USA/Card A/01-GZLE-Luigi.gci", false, 4, MTIME),
                ),
                entries,
            )
        }

    @Test
    fun walkOfAMissingFolderIsNull() =
        runTest {
            assertNull(access.walk("${root.path}/StateSaves", 2))
        }

    @Test
    fun copiesAndHashesAFile() =
        runTest {
            file("StateSaves/GZLE01.s01", "abc")
            val into = File(root, "copy")
            access.copy("${root.path}/StateSaves/GZLE01.s01", into)
            assertEquals("abc", into.readText())
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                access.sha256("${root.path}/StateSaves/GZLE01.s01"),
            )
        }

    @Test
    fun writesAndRemovesAFile() =
        runTest {
            val from = File(root, "download").apply { writeText("pulled") }
            val target = "${root.path}/GC/EUR/Card A/01-GZLP-x.gci"
            access.write(target, from)
            assertEquals("pulled", File(target).readText())
            access.remove(target)
            assertFalse(File(target).exists())
        }

    @Test
    fun writeIsForcedBeforeTheRename() =
        runTest {
            val log = mutableListOf<String>()
            val target = File(root, "save.gci").apply { writeText("old") }
            val forcing =
                LocalRootAccess {
                    part,
                    path,
                    mtimeMs,
                    ->
                    settle(RecordingChannel(part, log) { target.readText() }, path, mtimeMs)
                }
            forcing.write(target.path, File(root, "download").apply { writeText("pulled") })
            assertEquals(listOf("force(true) old"), log)
            assertEquals("pulled", target.readText())
        }

    private companion object {
        const val MTIME = 1_700_000_000_000L
    }

    @Test
    fun nothingPassesForMissingWithoutFileAccess() {
        val save = file("save.srm", "save")
        var allowed = false
        val access = LocalRootAccess(allowed = { allowed })
        runBlocking {
            assertFailsWith<IOException> { access.exists(save.path) }
            assertFailsWith<IOException> { access.walk(root.path, 1) }
            assertFailsWith<IOException> { access.readText(save.path) }
            assertFailsWith<IOException> { access.remove(save.path) }
            assertFailsWith<IOException> { access.write(save.path, save) }
            allowed = true
            assertTrue(access.exists(save.path))
        }
        assertEquals("save", save.readText())
    }
}
