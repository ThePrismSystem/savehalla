package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

class WriteInPlaceTest {
    private val root: File = Files.createTempDirectory("in-place").toFile().canonicalFile
    private val folder = File(root, "data/data/org.pkg/files").apply { mkdirs() }
    private val drive = File(folder, "hdd.img").apply { writeText("0123456789") }
    private val policy = PathPolicy(setOf("org.pkg"), emptyList(), root.path)

    private object Device :
        HelperFiles,
        PinnedFolders by PathFolders() {
        override fun likeFile(
            model: File,
            target: File,
        ) = error("No file is made")

        override fun likeFolder(
            folder: File,
            target: File,
        ) = error("No folder is made")
    }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun write(
        path: String,
        offset: Long = 0,
    ) = Device.writeAt(policy, WriteAt(5, "/data/data/org.pkg/files/$path", offset), "ab".toByteArray())

    private fun refusal(
        path: String,
        offset: Long = 0,
    ) = assertIs<Failure>(write(path, offset)).code

    @Test
    fun onlyTheGivenPartChanges() {
        assertEquals(Ok(5), write("hdd.img", 3))
        assertEquals("012ab56789", drive.readText())
        assertEquals(Ok(5), write("hdd.img", 10))
        assertEquals("012ab56789ab", drive.readText())
    }

    @Test
    fun aPartOutsideTheFileIsRefused() {
        listOf(-1L, 11L).forEach { assertEquals(FailureCode.BAD_REQUEST, refusal("hdd.img", it)) }
        assertEquals("0123456789", drive.readText())
    }

    @Test
    fun nothingIsMade() {
        File(folder, "GC").mkdir()
        assertIs<Failure>(write("new.img"))
        assertIs<Failure>(write("GC"))
        assertEquals(FailureCode.NOT_FOUND, refusal("none/hdd.img"))
        assertFalse(File(folder, "new.img").exists())
    }

    @Test
    fun aLinkAndAnotherAppsFileArentWritten() {
        val other = File(root, "data/data/other.app/x").apply { parentFile?.mkdirs() }
        other.writeText("keep")
        Files.createSymbolicLink(File(folder, "link.img").toPath(), other.toPath())
        assertFails { write("link.img") }
        assertFailsWith<PathRejected> { write("../../other.app/x") }
        assertEquals("keep", other.readText())
    }

    /** Refused by an answer or an error, which the helper answers with. */
    private fun assertFails(run: () -> HelperResponse) = assertFalse(runCatching(run).getOrNull() is Ok)
}
