package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.library.FileHasher
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/** RomM's hash of a state file: the MD5 of its bytes, or for a zip, of its sorted `name:md5` lines. */
object RommStateHash {
    /** Whether RomM would give [file] the hash [remote]. False for a zip Java can't read. */
    fun isSame(
        file: File,
        remote: String,
    ): Boolean = of(file).equals(remote, ignoreCase = true)

    private fun of(file: File): String? {
        val zip =
            try {
                ZipFile(file)
            } catch (_: IOException) {
                return FileHasher.hash(file).md5
            }
        return try {
            zip.use(::ofEntries)
        } catch (_: IOException) {
            // PCSX2 can compress a state in a way that Java's zip reader doesn't know.
            null
        }
    }

    private fun ofEntries(zip: ZipFile): String {
        val lines =
            zip
                .entries()
                .asSequence()
                .filterNot { it.isDirectory }
                .sortedBy { it.name }
                .map { entry ->
                    val md5 = MessageDigest.getInstance("MD5")
                    zip.getInputStream(entry).use { from ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        generateSequence { from.read(buffer).takeIf { it >= 0 } }.forEach { md5.update(buffer, 0, it) }
                    }
                    "${entry.name}:${md5.hex()}"
                }.joinToString("\n")
        return MessageDigest.getInstance("MD5").apply { update(lines.toByteArray()) }.hex()
    }

    private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
}
