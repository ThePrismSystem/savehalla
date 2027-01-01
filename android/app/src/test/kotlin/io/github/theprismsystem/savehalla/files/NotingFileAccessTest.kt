package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.PosixFileAccess
import com.nendo.sigil.SigilFileAccess
import com.nendo.sigil.SigilFolderFileAccess
import com.nendo.sigil.SigilPartFileAccess
import com.nendo.sigil.SigilRenameFileAccess
import com.nendo.sigil.SigilStreamFileAccess
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.sync.Redirects
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NotingFileAccessTest {
    private val root = Files.createTempDirectory("noting").toFile()
    private val noted = mutableListOf<String>()

    /** Notes the path, and whether the file was there at that moment. */
    private fun SigilFileAccess.noted() =
        noting { noted += "${File(it).relativeTo(root)} ${if (File(it).exists()) "there" else "new"}" }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun plainFilesKeepEveryAbilityAndNoteEachWriteFirst() {
        val access = PosixFileAccess.noted()
        File(root, "a.sav").writeText("old")
        assertTrue(access.write(root.path, "a.sav", "new".toByteArray()))
        assertTrue(assertIs<SigilPartFileAccess>(access).writeAt(root.path, "a.sav", 0, "N".toByteArray()))
        assertTrue(assertIs<SigilFolderFileAccess>(access).makeFolder(root.path, "sub"))
        assertNotNull(assertIs<SigilStreamFileAccess>(access).open(root.path, "a.sav")).use {
            assertTrue(access.writeFrom(root.path, "sub/b.sav", it))
        }
        assertTrue(assertIs<SigilRenameFileAccess>(access).rename(root.path, "sub/b.sav", "c.sav"))
        assertEquals(listOf("a.sav there", "a.sav there", "sub/b.sav new", "c.sav new"), noted)
        assertEquals("New", access.read(root.path, "c.sav")?.decodeToString())
        assertEquals(setOf("a.sav", "c.sav", "sub"), access.list(root.path, "")?.map { it.name }?.toSet())
        assertTrue(access.remove(root.path, "c.sav"))
        assertEquals("c.sav there", noted.last())
        // Sigil removes a folder only once it's empty.
        access.remove(root.path, "sub/")
        assertEquals(5, noted.size)
    }

    @Test
    fun helpersAccessStreamsAndMakesFolders() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val helper = FakeHelper(root, setOf("org.pkg"), scope)
        try {
            val access = RootFileAccess(helper.session).noted()
            assertIs<SigilStreamFileAccess>(access)
            assertFalse(access is SigilRenameFileAccess)
            // A save's empty folders come back through the helper too.
            File(root, "data/data/org.pkg/files").mkdirs()
            assertTrue(assertIs<SigilFolderFileAccess>(access).makeFolder("/data/data/org.pkg/files", "empty"))
            assertTrue(File(root, "data/data/org.pkg/files/empty").isDirectory)
            // So does a part of a drive image, in more than one request when it is large.
            val drive = File(root, "data/data/org.pkg/files/hdd.img").apply { writeBytes(ByteArray(LARGE + 2)) }
            val parts = assertIs<SigilPartFileAccess>(access)
            assertTrue(parts.writeAt("/data/data/org.pkg/files", "hdd.img", 1, ByteArray(LARGE) { 7 }))
            assertEquals(List(LARGE + 2) { if (it in 1..LARGE) 7 else 0 }, drive.readBytes().map { it.toInt() })
            assertFailsWith<IOException> { parts.writeAt("/data/data/org.pkg/files", "gone.img", 0, byteArrayOf(1)) }
        } finally {
            helper.close()
            scope.cancel()
        }
    }

    @Test
    fun accessWithoutStreamsGainsNone() {
        val access = object : SigilFileAccess by PosixFileAccess {}.noted()
        assertFalse(access is SigilStreamFileAccess)
        assertTrue(access.write(root.path, "d.sav", byteArrayOf(1)))
        assertEquals(listOf("d.sav new"), noted)
    }

    @Test
    fun movedFoldersAreNotedAndMade() {
        val moved = File(root, "sd").apply { mkdirs() }
        val access = RedirectedFileAccess(Redirects(mapOf("saves" to moved.path))) { PosixFileAccess }.noted()
        assertTrue(access.write(root.path, "saves/a.sav", byteArrayOf(1)))
        assertTrue(assertIs<SigilFolderFileAccess>(access).makeFolder(root.path, "saves/empty"))
        assertTrue(File(moved, "empty").isDirectory)
        assertEquals(1, noted.size)
    }

    private companion object {
        /** More than one request to the helper holds. */
        const val LARGE = FrameCodec.MAX_PAYLOAD + 10
    }
}
