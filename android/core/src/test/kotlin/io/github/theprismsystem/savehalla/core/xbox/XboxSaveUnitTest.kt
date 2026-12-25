package io.github.theprismsystem.savehalla.core.xbox

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class XboxSaveUnitTest {
    private val dir: File = Files.createTempDirectory("xbox").toFile()
    private val time = 1_766_000_000_000L
    private val entries =
        listOf(
            XboxSaveUnit.Entry("UDATA/4d530064/TitleMeta.xbx", "meta".encodeToByteArray(), time),
            XboxSaveUnit.Entry("UDATA/4d530064/0001/SaveMeta.xbx", "save".encodeToByteArray(), time + 2_000),
            XboxSaveUnit.Entry("TDATA/4d530064/cache.bin", "cache".encodeToByteArray(), time + 4_000),
        )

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
            XboxSaveUnit.members(listing, "4D530064"),
        )
    }

    @Test
    fun entriesSpellTheFoldersAsTheKernelDoes() {
        assertEquals("UDATA/4d530064/0001/SaveMeta.xbx", XboxSaveUnit.entryName("udata/4D530064/0001/SaveMeta.xbx"))
    }

    @Test
    fun hashesAreRommsOwn() {
        assertEquals("6f63dba96a66e6828b509179c0ed2132", XboxSaveUnit.contentHash(entries))
        assertEquals("6f63dba96a66e6828b509179c0ed2132", XboxSaveUnit.identityHash(entries))
    }

    @Test
    fun oneFilesIdentityIsItsOwnHash() {
        val one = entries.take(1)
        assertEquals("ef8f5b0290903f5c341ae1ae5a5b68b2", XboxSaveUnit.contentHash(one))
        assertEquals("e9a23cbc455158951716b440c3d165e0", XboxSaveUnit.identityHash(one))
    }

    @Test
    fun aWrittenUnitReadsBackWithItsTimes() {
        val unit = File(dir, "unit.zip")
        XboxSaveUnit.write(entries, unit)
        val read = XboxSaveUnit.read(unit, "4D530064")
        assertEquals(entries.map { it.name }.sorted(), read.map { it.name })
        assertEquals(entries.sortedBy { it.name }.map { it.mtimeMs }, read.map { it.mtimeMs })
        assertEquals("save", read.single { it.name.endsWith("SaveMeta.xbx") }.bytes.decodeToString())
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
            assertFailsWith<IOException>(name) { XboxSaveUnit.read(unit, "4d530064") }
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
        assertFailsWith<IOException> { XboxSaveUnit.read(unit, "4d530064") }
    }
}
