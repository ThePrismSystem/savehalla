package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.SigilFileEntry
import com.nendo.sigil.SigilReadable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RootFileAccessTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root: File = Files.createTempDirectory("rootfiles").toFile().canonicalFile
    private val files = File(root, "data/data/org.pkg/files").also { it.mkdirs() }
    private val helper = FakeHelper(root, setOf("org.pkg"), scope)
    private val access = RootFileAccess(helper.session)

    init {
        File(files, "GC/USA").mkdirs()
        File(files, "digits.txt").writeText("0123456789")
    }

    @AfterTest
    fun cleanUp() {
        helper.close()
        scope.cancel()
        root.deleteRecursively()
    }

    @Test
    fun listsFolder() {
        assertEquals(listOf(SigilFileEntry("USA", true)), access.list(ROOT, "GC"))
        val top = requireNotNull(access.list(ROOT, ""))
        assertTrue(SigilFileEntry("digits.txt", false) in top, top.toString())
        assertTrue(SigilFileEntry("GC", true) in top)
    }

    @Test
    fun listOfMissingFolderIsNull() {
        assertNull(access.list(ROOT, "none"))
    }

    @Test
    fun readsWholeFile() {
        assertEquals("0123456789", access.read(ROOT, "digits.txt")?.decodeToString())
    }

    @Test
    fun readsFileLargerThanOneFrame() {
        val bytes = Random(1).nextBytes(BIG)
        File(files, "big.bin").writeBytes(bytes)
        assertContentEquals(bytes, access.read(ROOT, "big.bin"))
    }

    @Test
    fun readOfMissingFileIsNull() {
        assertNull(access.read(ROOT, "none.bin"))
        assertNull(access.open(ROOT, "none.bin"))
    }

    @Test
    fun opensAndReadsAcrossChunks() {
        val bytes = Random(2).nextBytes(BIG)
        File(files, "big.bin").writeBytes(bytes)
        val readable = requireNotNull(access.open(ROOT, "big.bin"))
        assertEquals(BIG.toLong(), readable.size)
        assertContentEquals(bytes, readable.use { readAll(it) })
        assertTrue(helper.reads.get() >= 3, "only ${helper.reads.get()} reads")
    }

    @Test
    fun fileThatShrinksEndsTheRead() {
        File(files, "big.bin").writeBytes(Random(3).nextBytes(BIG))
        val readable = requireNotNull(access.open(ROOT, "big.bin"))
        File(files, "big.bin").writeBytes(ByteArray(SHRUNK))
        var outcome: Result<ByteArray>? = null
        val reader = thread { outcome = runCatching { readable.use { readAll(it) } } }
        reader.join(READ_WAIT_MS)
        assertFalse(reader.isAlive, "the read never ended")
        val error = assertIs<IOException>(outcome?.exceptionOrNull())
        assertTrue("changed" in error.message.orEmpty(), error.message)
    }

    @Test
    fun wholeReadOfAFileThatShrinksFails() {
        File(files, "big.bin").writeBytes(Random(4).nextBytes(BIG))
        // Cut between the size check and the read, as an emulator rewriting it would.
        helper.beforeRead = { File(files, "big.bin").writeBytes(ByteArray(SHRUNK)) }
        val error = assertFailsWith<IOException> { access.read(ROOT, "big.bin") }
        assertTrue("changed" in error.message.orEmpty(), error.message)
    }

    @Test
    fun readAtTheEndIsMinusOne() {
        requireNotNull(access.open(ROOT, "digits.txt")).use {
            assertEquals(-1, it.read(10, ByteArray(4), 0, 4))
            assertEquals(2, it.read(8, ByteArray(4), 1, 3))
        }
    }

    @Test
    fun pathOutsideTheAllowedFoldersFails() {
        assertFailsWith<IOException> { access.read("/data/data/other", "x") }
        assertFailsWith<IOException> { access.list("/data/data/other", "") }
    }

    @Test
    fun goneHelperFails() {
        helper.kill()
        assertFailsWith<IOException> { access.read(ROOT, "digits.txt") }
    }

    @Test
    fun writeReplacesAFile() {
        assertTrue(access.write(ROOT, "digits.txt", "abc".encodeToByteArray()))
        assertEquals("abc", File(files, "digits.txt").readText())
    }

    @Test
    fun aTimedWriteKeepsItsTime() {
        assertTrue(access.write(ROOT, "digits.txt", "abc".encodeToByteArray(), 1_700_000_000_000))
        assertEquals(1_700_000_000_000, File(files, "digits.txt").lastModified())
    }

    @Test
    fun theFilesTimeIsRead() {
        File(files, "digits.txt").setLastModified(1_700_000_000_000)
        assertEquals(1_700_000_000_000, access.mtime(ROOT, "digits.txt"))
        assertEquals(null, access.mtime(ROOT, "gone.txt"))
    }

    @Test
    fun aFolderHasNoTime() {
        File(files, "folder").mkdirs()
        assertEquals(null, access.mtime(ROOT, "folder"))
    }

    @Test
    fun timeOutsideAllowedFoldersFails() {
        assertFailsWith<IOException> { access.mtime("/data/data/other/files", "x.bin") }
    }

    @Test
    fun writeFromCopiesALargeFileInParts() {
        val bytes = ByteArray(BIG) { it.toByte() }
        File(files, "big.bin").writeBytes(bytes)
        val source = requireNotNull(access.open(ROOT, "big.bin"))
        assertTrue(access.writeFrom(ROOT, "GC/EUR/copy.bin", source))
        assertContentEquals(bytes, File(files, "GC/EUR/copy.bin").readBytes())
    }

    @Test
    fun removeDeletesAFileOnce() {
        assertTrue(access.remove(ROOT, "digits.txt"))
        assertFalse(File(files, "digits.txt").exists())
        assertFalse(access.remove(ROOT, "digits.txt"))
    }

    @Test
    fun removeOfAFolderFails() {
        assertFailsWith<IOException> { access.remove(ROOT, "GC") }
    }

    @Test
    fun writeOutsideAllowedFoldersFails() {
        assertFailsWith<IOException> { access.write("/data/data/other/files", "x.bin", byteArrayOf(1)) }
    }

    private fun readAll(readable: SigilReadable): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BIG)
        var position = 0L
        while (true) {
            val count = readable.read(position, buffer, 0, buffer.size)
            if (count < 0) break
            out.write(buffer, 0, count)
            position += count
        }
        return out.toByteArray()
    }

    @Test
    fun makesAFolderWithTheOnesAboveIt() {
        assertTrue(access.makeFolder(ROOT, "saves/slot/empty"))
        assertTrue(File(files, "saves/slot/empty").isDirectory)
        // One that's there already is fine.
        assertTrue(access.makeFolder(ROOT, "GC/USA"))
        assertFailsWith<IOException> { access.makeFolder(ROOT, "digits.txt/sub") }
    }

    private companion object {
        const val SHRUNK = 10
        const val READ_WAIT_MS = 10_000L
        const val ROOT = "/data/data/org.pkg/files"
        const val BIG = 3 shl 20
    }
}
