package io.github.theprismsystem.savehalla.core.files

import io.github.theprismsystem.savehalla.core.helper.PathFolders
import io.github.theprismsystem.savehalla.core.helper.PathRejected
import io.github.theprismsystem.savehalla.core.helper.PinnedFolders
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FolderWalkTest {
    private val root: File = Files.createTempDirectory("walk").toFile()

    init {
        listOf("a/save.bin", "b/deep/save.bin", "c.bin").forEach { path ->
            File(root, path).apply { parentFile.mkdirs() }.writeText("x")
        }
    }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun paths(walked: Walked) = walked.entries.map { it.path }.sorted()

    @Test
    fun listsDownToTheDepthAskedFor() {
        assertEquals(listOf("a", "b", "c.bin"), paths(FolderWalk.walk(root, 1)))
        val whole = FolderWalk.walk(root, 9)
        assertEquals(listOf("a", "a/save.bin", "b", "b/deep", "b/deep/save.bin", "c.bin"), paths(whole))
        assertEquals(false, whole.truncated)
        assertEquals(Walked(emptyList()), FolderWalk.walk(root, 0))
    }

    @Test
    fun aMissingFolderIsAListCutShort() {
        assertEquals(Walked(emptyList(), truncated = true), FolderWalk.walk(File(root, "gone"), 3))
    }

    @Test
    fun aLinkIsListedAndNotFollowed() {
        Files.createSymbolicLink(File(root, "a/link").toPath(), File(root, "b").toPath())
        assertEquals(
            listOf("a", "a/link", "a/save.bin", "b", "b/deep", "b/deep/save.bin", "c.bin"),
            paths(FolderWalk.walk(root, 9)),
        )
    }

    /** What the emulator changes between the listing and the look at each name. */
    @Test
    fun whatChangesDuringTheWalkIsLeftOut() {
        val real = PathFolders()
        val changing =
            object : PinnedFolders by real {
                override fun openChild(
                    dir: Int,
                    name: String,
                ): Int = if (name == "b") throw PathRejected(name) else real.openChild(dir, name)

                override fun pathOf(
                    dir: Int,
                    name: String,
                ): File = if (name == "c.bin") File(root, "deleted") else real.pathOf(dir, name)
            }
        val walked = FolderWalk.walk(changing, changing.open(root), 9)
        assertEquals(listOf("a", "a/save.bin", "b"), paths(walked))
        assertTrue(walked.truncated)
    }
}
