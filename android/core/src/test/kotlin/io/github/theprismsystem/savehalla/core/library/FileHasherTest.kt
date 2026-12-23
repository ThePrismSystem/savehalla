package io.github.theprismsystem.savehalla.core.library

import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class FileHasherTest {
    @Test
    fun hashesKnownBytes() {
        val file = File.createTempFile("abc", ".bin").also { it.writeText("abc") }
        try {
            assertEquals(
                FileHashes("352441c2", "900150983cd24fb0d6963f7d28e17f72", "a9993e364706816aba3e25717850c26c9cd0d89d"),
                FileHasher.hash(file),
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun hashesAcrossBuffers() {
        val dir = Files.createTempDirectory("hash").toFile()
        try {
            val bytes = Random(3).nextBytes(3 * 1024 * 1024 + 17)
            val file = File(dir, "big.bin").also { it.writeBytes(bytes) }
            val crc =
                java.util.zip
                    .CRC32()
                    .apply { update(bytes) }
                    .value
            assertEquals("%08x".format(crc), FileHasher.hash(file).crc32)
        } finally {
            dir.deleteRecursively()
        }
    }
}
