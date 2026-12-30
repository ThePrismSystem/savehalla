package io.github.theprismsystem.savehalla.files

import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.HelperRequestHandler
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.sync.FileTooLarge
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HelperRootAccessTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val root: File = Files.createTempDirectory("helperroot").toFile().canonicalFile
    private val files = File(root, "data/data/org.pkg/files").also { it.mkdirs() }
    private val helper = FakeHelper(root, setOf("org.pkg"), scope)
    private val access = HelperRootAccess(helper.session)

    @AfterTest
    fun cleanUp() {
        helper.close()
        scope.cancel()
        root.deleteRecursively()
    }

    @Test
    fun accessDeniedThrowsAndNotFoundIsMissing() =
        runBlocking {
            File(files, "Config").mkdirs()
            File(files, "Config/emu.ini").writeText("[Saves]")
            assertTrue(access.exists("$OWN/Config"))
            assertFalse(access.exists("$OWN/none"))
            assertEquals("[Saves]", access.readText("$OWN/Config/emu.ini"))
            assertNull(access.readText("$OWN/none.ini"))
            assertNull(access.walk("$OWN/none", 2))

            File(files, "huge.ini").writeBytes(ByteArray(HelperRequestHandler.MAX_TEXT + 1))
            assertFailsWith<FileTooLarge> { access.readText("$OWN/huge.ini") }

            assertFailsWith<IOException> { access.exists("$OTHER/saves") }
            assertFailsWith<IOException> { access.readText("$OTHER/emu.ini") }
            assertFailsWith<IOException> { access.walk(OTHER, 2) }
            Unit
        }

    @Test
    fun theFoldersAnAppMayOpenAreUnknownWhenTheHelperCannotSay() =
        runBlocking {
            val folder = FolderGrants(setOf(FakeHelper.FOLDER), allFiles = false)
            assertEquals(folder, access.grants(FakeHelper.WITH_FOLDER))
            assertNull(access.grants("org.pkg"))
        }

    @Test
    fun copiesHashesWritesAndRemovesFiles() =
        runBlocking {
            val save = ByteArray(FrameCodec.MAX_PAYLOAD + 1) { it.toByte() }
            val mine = File(root, "mine").apply { writeBytes(save) }
            access.write("$OWN/saves/a.sav", mine)
            assertContentEquals(save, File(files, "saves/a.sav").readBytes())

            val copy = File(root, "copy")
            access.copy("$OWN/saves/a.sav", copy)
            assertContentEquals(save, copy.readBytes())
            assertEquals(FileHasher.sha256(mine), access.sha256("$OWN/saves/a.sav"))

            access.remove("$OWN/saves/a.sav")
            assertFalse(File(files, "saves/a.sav").exists())
        }

    @Test
    fun refusedCopiesHashesWritesAndRemovalsThrow() =
        runBlocking<Unit> {
            val mine = File(root, "mine").apply { writeText("save") }
            assertFailsWith<IOException> { access.copy("$OWN/none", File(root, "copy")) }
            assertFailsWith<IOException> { access.sha256("$OWN/none") }
            assertFailsWith<IOException> { access.write("$OTHER/a.sav", mine) }
            assertFailsWith<IOException> { access.remove("$OTHER/a.sav") }
        }

    @Test
    fun aFileCutShortWhileItIsReadThrows() =
        runBlocking<Unit> {
            val save = File(files, "a.sav").apply { writeBytes(ByteArray(FrameCodec.MAX_PAYLOAD * 2)) }
            helper.beforeRead = { if (helper.reads.get() == 2) save.writeText("cut") }
            assertFailsWith<IOException> { access.copy("$OWN/a.sav", File(root, "copy")) }
        }

    private companion object {
        const val OWN = "/data/data/org.pkg/files"
        const val OTHER = "/data/data/other/files"
    }
}
