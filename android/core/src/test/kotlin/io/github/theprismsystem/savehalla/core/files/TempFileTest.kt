package io.github.theprismsystem.savehalla.core.files

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class TempFileTest {
    private val root: File = Files.createTempDirectory("temp-file").toFile()
    private val folder = File(root, "work")

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun makesTheFolderAndDeletesTheFile() {
        val text =
            folder.withTemp("unit") {
                it.writeText("save")
                it.readText()
            }
        assertEquals("save", text)
        assertFalse(File(folder, "unit").exists())
    }

    @Test
    fun deletesTheFileWhenTheBlockFails() {
        assertFailsWith<IOException> {
            folder.withTemp("unit") {
                it.writeText("save")
                throw IOException("no")
            }
        }
        assertFalse(File(folder, "unit").exists())
    }
}
