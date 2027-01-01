package io.github.theprismsystem.savehalla.core.packed

import io.github.theprismsystem.savehalla.core.definitions.PackedSaves
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class FolderUnitTest {
    private val saves = PackedSaves(listOf("UDATA/{save_id}/", "TDATA/{save_id}/"), lowerCase = true)
    private val files = filesOf("4D530064")
    private val dir: File = Files.createTempDirectory("xbox").toFile()
    private val time = 1_766_000_000_000L
    private val entries =
        listOf(
            FolderUnit.Entry("UDATA/4d530064/TitleMeta.xbx", "meta".encodeToByteArray(), time),
            FolderUnit.Entry("UDATA/4d530064/0001/SaveMeta.xbx", "save".encodeToByteArray(), time + 2_000),
            FolderUnit.Entry("TDATA/4d530064/cache.bin", "cache".encodeToByteArray(), time + 4_000),
        )

    private fun filesOf(saveId: String) = saves.of(GameIdentity("xbox", "4D530064", saveId, "", 0))

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    @Test
    fun aGamesSavesAreItsTwoFolders() {
        val listing =
            listOf(
                "UDATA/4d530064/TitleMeta.xbx",
                "udata/4D530064/0001/SaveMeta.xbx",
                "TDATA/4d530064/cache.bin",
                "UDATA/4d530065/TitleMeta.xbx",
                "UDATA/4d530064",
                "CACHE/4d530064/x",
            )
        assertEquals(
            listOf("TDATA/4d530064/cache.bin", "UDATA/4d530064/TitleMeta.xbx", "udata/4D530064/0001/SaveMeta.xbx"),
            files.among(listing),
        )
    }

    @Test
    fun entriesSpellTheFoldersAsTheKernelDoes() {
        assertEquals("UDATA/4d530064/0001/SaveMeta.xbx", files.nameOf("udata/4D530064/0001/SaveMeta.xbx"))
    }

    @Test
    fun hashesAreRommsOwn() {
        assertEquals("6f63dba96a66e6828b509179c0ed2132", FolderUnit.contentHash(entries))
    }

    @Test
    fun oneFileIsHashedLikeSeveral() {
        val one = entries.take(1)
        assertEquals("ef8f5b0290903f5c341ae1ae5a5b68b2", FolderUnit.contentHash(one))
    }

    @Test
    fun aWrittenUnitReadsBackWithItsTimes() {
        val unit = File(dir, "unit.zip")
        assertEquals(FolderUnit.contentHash(entries), FolderUnit.write(entries, unit))
        FolderUnit.read(unit, files) { read ->
            assertEquals(entries.map { it.name }.sorted(), read.map { it.name })
            assertEquals(entries.sortedBy { it.name }.map { it.mtimeMs }, read.map { it.mtimeMs })
            val save = read.single { it.name.endsWith("SaveMeta.xbx") }
            assertEquals("save", save.open().use { it.readBytes() }.decodeToString())
        }
    }

    /** A game can have more save files than fit in memory. */
    @Test
    fun onlyOneFileIsOpenAtATime() {
        var isOpen = false
        val watched =
            entries.map { entry ->
                FolderUnit.Entry(entry.name, entry.mtimeMs) {
                    assertFalse(isOpen)
                    isOpen = true
                    object : FilterInputStream(entry.open()) {
                        override fun close() = super.close().also { isOpen = false }
                    }
                }
            }
        val hash = FolderUnit.write(watched, File(dir, "unit.zip"))
        assertEquals(hash, FolderUnit.contentHash(watched))
        assertFalse(isOpen)
    }

    @Test
    fun aUnitWithFilesOutsideTheGameIsRefused() {
        for (name in listOf("UDATA/4d530065/x", "UDATA/4d530064/../../x", "TitleMeta.xbx", "/UDATA/4d530064/x")) {
            val unit = File(dir, "bad.zip")
            ZipOutputStream(unit.outputStream()).use {
                it.putNextEntry(ZipEntry(name))
                it.write(1)
                it.closeEntry()
            }
            assertFailsWith<IOException>(name) { FolderUnit.read(unit, files) {} }
        }
    }

    @Test
    fun aUnitWithoutFilesIsRefused() {
        // Restoring it would remove the game's save and put nothing in its place.
        val unit = File(dir, "empty.zip")
        ZipOutputStream(unit.outputStream()).use {
            it.putNextEntry(ZipEntry("UDATA/4d530064/"))
            it.closeEntry()
        }
        assertFailsWith<IOException> { FolderUnit.read(unit, files) {} }
    }
}
