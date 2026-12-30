package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.library.FileHasher
import java.io.File
import java.io.IOException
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
                .joinToString("\n") { "${it.name}:${FileHasher.hash(zip.getInputStream(it)).md5}" }
        return FileHasher.hash(lines.byteInputStream()).md5
    }
}
