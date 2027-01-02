package io.github.theprismsystem.savehalla.core.library

import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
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
    fun hash(file: File): FileHashes = hash(file.inputStream())

    /** As [hash], of what [input] gives. Closes it. */
    fun hash(input: InputStream): FileHashes {
        val crc = CRC32()
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        input.eachChunk { buffer, count ->
            LongReads.awaitTurn()
            crc.update(buffer, 0, count)
            md5.update(buffer, 0, count)
            sha1.update(buffer, 0, count)
        }
        return FileHashes("%08x".format(crc.value), hex(md5.digest()), hex(sha1.digest()))
    }

    /** [file]'s SHA-256, how SaveHalla tells whether a save on the device changed since the last sync. */
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().eachChunk { buffer, count -> digest.update(buffer, 0, count) }
        return hex(digest.digest())
    }

    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    /** The MD5 of what [input] gives, which also goes to [into]. */
    fun md5(
        input: InputStream,
        into: OutputStream? = null,
    ): String {
        val digest = MessageDigest.getInstance("MD5")
        input.eachChunk { buffer, count ->
            digest.update(buffer, 0, count)
            into?.write(buffer, 0, count)
        }
        return hex(digest.digest())
    }

    /** [bytes] in lower-case hex, as SaveHalla writes every hash. */
    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private inline fun InputStream.eachChunk(block: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(BUFFER)
        use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                block(buffer, count)
            }
        }
    }
}
