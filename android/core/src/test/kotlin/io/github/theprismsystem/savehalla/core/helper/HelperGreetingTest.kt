package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What the helper says to a greeting and about folders it can't see or list, and how it removes a folder. */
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
                besides: Int?,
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

    /** A folder whose listing fails, as on a failing card. */
    private class Unlistable(
        folder: File,
    ) : File(folder.path) {
        override fun listFiles(): Array<File>? = null
    }

    private class KeepOwners(
        private val unlistable: String? = null,
        private val folders: PathFolders = PathFolders(),
    ) : HelperFiles,
        PinnedFolders by folders {
        override fun pathOf(
            dir: Int,
            name: String,
        ): File = folders.pathOf(dir, name).let { if (it.name == unlistable) Unlistable(it) else it }

        override fun likeFile(
            model: File,
            target: File,
        ) = Unit

        override fun likeFolder(
            folder: File,
            target: File,
        ) = Unit
    }

    private fun handler(
        files: HelperFiles = KeepOwners(),
        mostPackages: Int = Int.MAX_VALUE,
    ) = HelperRequestHandler(
        policy = { PathPolicy(setOf("org.pkg"), emptyList(), root.path) },
        onHello = { HelloOk(it.id, HelperProtocol.VERSION, 7, "su", 0) },
        onWatch = {},
        files = files,
        emulators = emulators,
        mostPackages = mostPackages,
    )

    private val handler = handler()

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
    fun oneConnectionNamesNoMorePackagesThanItMay() {
        val narrow = handler(mostPackages = 1)
        val hello = { packages: List<String> -> narrow.handle(Hello(1, HelperProtocol.VERSION, 7, packages)).first }
        assertEquals(FailureCode.BAD_REQUEST, assertIs<Failure>(hello(listOf("org.pkg", "org.emu"))).code)
        assertIs<HelloOk>(hello(listOf("org.pkg")))
        assertIs<HelloOk>(hello(emptyList()))
    }

    @Test
    fun aFolderThatCannotBeListedIsAFailureAndNotAnEmptyFolder() {
        val list = ListDir(3, "/data/data/org.pkg/files/BASLUS-1")
        assertEquals(emptyList(), assertIs<Entries>(handler.handle(list).first).entries)
        val failing = handler(KeepOwners(unlistable = "BASLUS-1"))
        assertEquals(FailureCode.IO, assertIs<Failure>(failing.handle(list).first).code)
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
