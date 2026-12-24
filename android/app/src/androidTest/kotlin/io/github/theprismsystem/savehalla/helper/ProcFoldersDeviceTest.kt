package io.github.theprismsystem.savehalla.helper

import android.system.Os
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.helper.PathRejected
import io.github.theprismsystem.savehalla.core.helper.inFolderOf
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** The helper's pinned folders on Android, tried in the app's own folder: they need no root. */
@RunWith(AndroidJUnit4::class)
class ProcFoldersDeviceTest {
    private val base =
        File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "pinned-${System.nanoTime()}")
            .apply { mkdirs() }
    private val root = File(base, "root").apply { mkdirs() }
    private val outside = File(base, "outside").apply { mkdirs() }
    private val folders = ProcFolders()

    @After
    fun cleanUp() {
        base.deleteRecursively()
    }

    @Test
    fun openedFolderStaysPutWhenSwappedForALink() {
        val saves = File(root, "saves").apply { mkdirs() }
        folders.inFolderOf(root, File(saves, "save.gci")) { dir, name ->
            Files.move(saves.toPath(), File(root, "moved").toPath())
            Files.createSymbolicLink(saves.toPath(), outside.toPath())
            folders.pathOf(dir, name).writeText("gci")
        }
        assertEquals("gci", File(root, "moved/save.gci").readText())
        assertEquals(emptyList(), outside.list().orEmpty().toList())
    }

    @Test
    fun linkOnTheWayIsRefused() {
        Files.createSymbolicLink(File(root, "saves").toPath(), outside.toPath())
        assertFailsWith<PathRejected> { folders.inFolderOf(root, File(root, "saves/save.gci")) { _, _ -> } }
    }

    @Test
    fun missingFolderAndAFileForAFolderAreTold() {
        File(root, "file").writeText("x")
        assertFailsWith<NoSuchFileException> { folders.inFolderOf(root, File(root, "none/save.gci")) { _, _ -> } }
        assertFailsWith<NotDirectoryException> { folders.inFolderOf(root, File(root, "file/save.gci")) { _, _ -> } }
    }

    @Test
    fun pipeAndLinkAreNotOpenedAsFiles() {
        Os.mkfifo(File(root, "pipe").path, PIPE_MODE)
        File(outside, "save.gci").writeText("outside")
        Files.createSymbolicLink(File(root, "link").toPath(), File(outside, "save.gci").toPath())
        folders.inFolderOf(root, File(root, "pipe")) { dir, name -> assertNull(folders.openRegular(dir, name)) }
        assertFailsWith<PathRejected> {
            folders.inFolderOf(root, File(root, "link")) { dir, name -> folders.openRegular(dir, name) }
        }
    }

    @Test
    fun fileIsReadThroughItsFolderAndClosed() {
        File(root, "save.gci").writeText("gci")
        val dir = folders.open(root)
        val before = File("/proc/self/fd").list().orEmpty().size
        val text =
            folders.openRegular(dir, "save.gci")?.use {
                String(
                    java.nio.channels.Channels
                        .newInputStream(it)
                        .readBytes(),
                )
            }
        folders.close(dir)
        assertEquals("gci", text)
        assertFalse(File("/proc/self/fd").list().orEmpty().size > before, "a descriptor was left open")
    }

    private companion object {
        const val PIPE_MODE = 0b110_000_000
    }
}
