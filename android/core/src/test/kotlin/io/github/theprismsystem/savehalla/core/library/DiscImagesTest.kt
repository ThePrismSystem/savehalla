package io.github.theprismsystem.savehalla.core.library

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiscImagesTest {
    private val dir: File = Files.createTempDirectory("images").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun disc(nameAt: Int) = ByteArray(40_000).also { "CD001".toByteArray().copyInto(it, nameAt) }

    private fun holds(
        name: String,
        bytes: ByteArray,
    ) = DiscImages.holds(File(dir, name).apply { writeBytes(bytes) })

    private fun packed(bytes: ByteArray) =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    @Test
    fun aDiscIsKnownByItsFileSystem() {
        assertTrue(holds("a.bin", disc(0x8001)))
        assertTrue(holds("a.bin", disc(16 * 2352 + 17)))
        assertTrue(holds("a.bin", disc(16 * 2352 + 25)))
        assertTrue(holds("a.iso.GZ", packed(disc(0x8001))))
    }

    @Test
    fun anythingElseIsNoDisc() {
        assertFalse(holds("a.bin", ByteArray(40_000)))
        assertFalse(holds("a.bin", ByteArray(10)))
        assertFalse(holds("a.gz", packed("settings".toByteArray())))
        assertFalse(holds("a.gz", disc(0x8001)))
    }

    @Test
    fun onlySomeExtensionsLeaveItOpen() {
        assertTrue(DiscImages.isUnsure(File("a.BIN")))
        assertFalse(DiscImages.isUnsure(File("a.iso")))
    }
}
