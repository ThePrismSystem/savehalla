package io.github.theprismsystem.savehalla.core.romm

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RommStateHashTest {
    private val dir: File = Files.createTempDirectory("statehash").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun md5(text: String) =
        MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun zip(vararg entries: Pair<String, String>): File =
        File(dir, "state.p2s").also { file ->
            ZipOutputStream(file.outputStream()).use { out ->
                entries.forEach { (name, text) ->
                    out.putNextEntry(ZipEntry(name))
                    out.write(text.toByteArray())
                    out.closeEntry()
                }
            }
        }

    @Test
    fun aPlainStateIsHashedAsItsBytes() {
        val state = File(dir, "a.s01").also { it.writeText("state") }
        assertTrue(RommStateHash.isSame(state, md5("state").uppercase()))
        assertFalse(RommStateHash.isSame(state, md5("other")))
    }

    @Test
    fun aZipIsHashedByItsSortedEntries() {
        val expected = md5("a.bin:${md5("one")}\nb.bin:${md5("two")}")
        assertTrue(RommStateHash.isSame(zip("b.bin" to "two", "folder/" to "", "a.bin" to "one"), expected))
    }

    @Test
    fun aZipWithAnUnknownCompressionIsNotTakenForTheSame() {
        val state = zip("a.bin" to "one")
        val bytes = state.readBytes()
        // Method 93 is Zstandard, in the entry's own header and in the central directory.
        val central = bytes.indexOf(byteArrayOf(0x50, 0x4b, 0x01, 0x02))
        bytes[LOCAL_METHOD] = ZSTANDARD
        bytes[central + CENTRAL_METHOD] = ZSTANDARD
        state.writeBytes(bytes)
        assertFalse(RommStateHash.isSame(state, md5("a.bin:${md5("one")}")))
    }

    private fun ByteArray.indexOf(part: ByteArray): Int =
        (0..size - part.size).first { at -> part.indices.all { this[at + it] == part[it] } }

    private companion object {
        const val LOCAL_METHOD = 8
        const val CENTRAL_METHOD = 10
        const val ZSTANDARD: Byte = 93
    }
}
