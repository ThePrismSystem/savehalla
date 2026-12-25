package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.PosixFileAccess
import com.nendo.sigil.SigilFileAccess
import com.nendo.sigil.SigilFileEntry
import io.github.theprismsystem.savehalla.core.sync.Redirects
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RedirectedFileAccessTest {
    private val dir: File = Files.createTempDirectory("redirected").toFile()
    private val root = File(dir, "app/files").apply { mkdirs() }
    private val global = File(dir, "sd/saves").apply { mkdirs() }
    private val picked = File(dir, "sd/zelda").apply { mkdirs() }
    private val picks = mutableListOf<String>()
    private val access =
        RedirectedFileAccess(
            Redirects(mapOf("saves" to global.path, "saves/0100A" to picked.path)),
        ) { path ->
            picks += path
            Folders
        }

    /** Plain files, as sigil's own access reads them. */
    private object Folders : SigilFileAccess {
        override fun list(
            root: String,
            path: String,
        ): List<SigilFileEntry>? = File(root, path).listFiles()?.map { SigilFileEntry(it.name, it.isDirectory) }

        override fun read(
            root: String,
            path: String,
        ): ByteArray? = File(root, path).takeIf { it.isFile }?.readBytes()

        override fun write(
            root: String,
            path: String,
            data: ByteArray,
        ): Boolean {
            File(root, path).apply { parentFile.mkdirs() }.writeBytes(data)
            return true
        }

        override fun remove(
            root: String,
            path: String,
        ): Boolean = File(root, path).delete()
    }

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    @Test
    fun readsComeFromThePickedFolder() {
        File(picked, "main").writeText("zelda")
        assertEquals("zelda", access.read(root.path, "saves/0100A/main")?.decodeToString())
        assertEquals("${picked.path}/main", picks.last())
    }

    @Test
    fun writesAndRemovesGoToTheGlobalFolder() {
        access.write(root.path, "saves/0100B/main", "new".encodeToByteArray())
        assertEquals("new", File(global, "0100B/main").readText())
        access.remove(root.path, "saves/0100B/main")
        assertFalse(File(global, "0100B/main").exists())
    }

    @Test
    fun listingTheSavesFolderShowsThePickedOneInPlaceOfTheGlobalCopy() {
        File(global, "0100A").mkdirs()
        File(global, "0100B").mkdirs()
        val names =
            access
                .list(root.path, "saves")
                .orEmpty()
                .map { it.name to it.isDirectory }
                .sortedBy { it.first }
        assertEquals(listOf("0100A" to true, "0100B" to true), names)
    }

    @Test
    fun aMissingFolderIsNull() {
        picked.deleteRecursively()
        global.deleteRecursively()
        assertNull(access.list(root.path, "saves"))
    }

    @Test
    fun listingTheSaveRootShowsTheMovedSavesFolder() {
        assertEquals(listOf("saves" to true), access.list(root.path, "").orEmpty().map { it.name to it.isDirectory })
    }

    @Test
    fun aMovedFolderThatIsGoneIsLeftOut() {
        picked.deleteRecursively()
        File(global, "0100B").mkdirs()
        assertEquals(listOf("0100B"), access.list(root.path, "saves").orEmpty().map { it.name })
    }

    @Test
    fun aPickedFolderIsListedWhenTheGlobalOneIsGone() {
        global.deleteRecursively()
        assertEquals(listOf("0100A"), access.list(root.path, "saves").orEmpty().map { it.name })
    }

    @Test
    fun foldersAreMadeWhereTheEmulatorKeepsThem() {
        val redirects = Redirects(mapOf("saves" to global.path))
        assertTrue(RedirectedFileAccess(redirects) { PosixFileAccess }.makeFolder(root.path, "saves/0100B/empty"))
        assertTrue(File(global, "0100B/empty").isDirectory)
        // Sigil refuses the restore when it can't make a folder the save has.
        assertFalse(RedirectedFileAccess(redirects) { Folders }.makeFolder(root.path, "saves/0100C"))
    }
}
