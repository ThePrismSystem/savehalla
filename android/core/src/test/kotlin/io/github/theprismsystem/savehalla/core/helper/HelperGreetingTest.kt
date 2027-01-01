package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What the helper says when it can't see the emulators' folders, and how it removes a folder. */
class HelperGreetingTest {
    private val root: File = Files.createTempDirectory("greeting").toFile().canonicalFile
    private val folder = File(root, "data/data/org.pkg/files/BASLUS-1").apply { mkdirs() }
    private var seesApps = true

    private val emulators =
        object : EmulatorControl {
            override fun knows(pkg: String) = pkg != "com.bank"

            override fun seesApps() = seesApps

            override fun running(
                look: Collection<String>,
                end: Boolean,
            ) = emptySet<String>()

            override fun ack(
                pkg: String,
                pid: Int,
            ) = false

            override fun resume(
                pkg: String,
                pid: Int,
            ) = Unit

            override fun releaseAll() = Unit

            override fun grants(pkg: String) =
                FolderGrants(setOf("content://b", "content://a"), allFiles = false).takeIf { pkg == "org.pkg" }

            override fun allowOverlay() = true

            override fun setBootLine(enabled: Boolean) = false
        }

    private object KeepOwners :
        HelperFiles,
        PinnedFolders by PathFolders() {
        override fun likeFile(
            model: File,
            target: File,
        ) = Unit

        override fun likeFolder(
            folder: File,
            target: File,
        ) = Unit
    }

    private val handler =
        HelperRequestHandler(
            policy = { PathPolicy(setOf("org.pkg"), emptyList(), root.path) },
            onHello = { HelloOk(it.id, HelperProtocol.VERSION, 7, "su", 0) },
            onWatch = {},
            files = KeepOwners,
            emulators = emulators,
        )

    private fun remove(path: String) = handler.handle(RemoveFile(4, "/data/data/org.pkg/files/$path")).first

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun tellsWhichFoldersAnEmulatorMayOpen() {
        val ask = { pkg: String -> handler.handle(ReadGrants(3, pkg)).first }
        assertEquals(Grants(3, listOf("content://a", "content://b"), allFiles = false), ask("org.pkg"))
        assertEquals(FailureCode.IO, assertIs<Failure>(ask("org.emu")).code)
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(ask("com.bank")).code)
    }

    @Test
    fun aHelperThatSeesNoOtherAppsSaysSo() {
        val hello = Hello(1, HelperProtocol.VERSION, 7, listOf("org.pkg"))
        assertIs<HelloOk>(handler.handle(hello).first)
        seesApps = false
        assertEquals(FailureCode.APPS_HIDDEN, assertIs<Failure>(handler.handle(hello).first).code)
    }

    @Test
    fun anEmptyFolderNamedAsOneIsRemoved() {
        val save = File(folder, "icon.sys").apply { writeText("x") }
        // Never one that still holds something.
        assertEquals(FailureCode.IO, assertIs<Failure>(remove("BASLUS-1/")).code)
        assertTrue(save.isFile)
        save.delete()
        assertIs<Ok>(remove("BASLUS-1/"))
        assertFalse(folder.exists())
        assertEquals(FailureCode.NOT_FOUND, assertIs<Failure>(remove("BASLUS-1/")).code)
    }
}
