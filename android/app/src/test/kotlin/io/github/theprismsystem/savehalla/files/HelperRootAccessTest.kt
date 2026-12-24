package io.github.theprismsystem.savehalla.files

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

            assertFailsWith<IOException> { access.exists("$OTHER/saves") }
            assertFailsWith<IOException> { access.readText("$OTHER/emu.ini") }
            assertFailsWith<IOException> { access.walk(OTHER, 2) }
            Unit
        }

    private companion object {
        const val OWN = "/data/data/org.pkg/files"
        const val OTHER = "/data/data/other/files"
    }
}
