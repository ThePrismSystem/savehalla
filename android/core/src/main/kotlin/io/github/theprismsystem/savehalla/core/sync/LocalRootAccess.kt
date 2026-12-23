package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.files.FolderWalk
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperFileWriter
import io.github.theprismsystem.savehalla.core.helper.HelperRequestHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Save root reads and writes with plain file I/O, for folders in shared storage the app can reach itself. */
class LocalRootAccess : SaveRootAccess {
    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) { File(path).exists() }

    override suspend fun readText(path: String): String? =
        withContext(Dispatchers.IO) {
            File(path).takeIf { it.isFile && it.length() <= HelperRequestHandler.MAX_TEXT }?.readText()
        }

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): List<FileEntry>? =
        withContext(Dispatchers.IO) {
            File(root).takeIf { it.isDirectory }?.let { FolderWalk.walk(it, maxDepth) }
        }

    override suspend fun copy(
        path: String,
        into: File,
    ) {
        withContext(Dispatchers.IO) { File(path).copyTo(into, overwrite = true) }
    }

    override suspend fun sha256(path: String): String =
        withContext(Dispatchers.IO) {
            val digest = MessageDigest.getInstance("SHA-256")
            File(path).inputStream().use { input ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }

    override suspend fun write(
        path: String,
        from: File,
    ) {
        withContext(Dispatchers.IO) {
            val target = File(path)
            target.parentFile.mkdirs()
            val part = File(path + HelperFileWriter.PART_SUFFIX)
            from.copyTo(part, overwrite = true)
            Files.move(
                part.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        }
    }

    override suspend fun remove(path: String) {
        withContext(Dispatchers.IO) { Files.delete(File(path).toPath()) }
    }

    private companion object {
        const val BUFFER = 1_048_576
    }
}
