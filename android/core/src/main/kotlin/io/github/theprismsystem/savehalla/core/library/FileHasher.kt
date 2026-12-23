package io.github.theprismsystem.savehalla.core.library

import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest
import java.util.zip.CRC32

/** A file's CRC32, MD5 and SHA-1, the hashes RomM keeps, in lower-case hex. */
@Serializable
data class FileHashes(
    val crc32: String,
    val md5: String,
    val sha1: String,
)

object FileHasher {
    private const val BUFFER = 1 shl 20

    /** Reads [file] once for all three hashes. */
    fun hash(file: File): FileHashes {
        val crc = CRC32()
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val buffer = ByteArray(BUFFER)
        file.inputStream().use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                crc.update(buffer, 0, count)
                md5.update(buffer, 0, count)
                sha1.update(buffer, 0, count)
            }
        }
        return FileHashes("%08x".format(crc.value), hex(md5.digest()), hex(sha1.digest()))
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
}
