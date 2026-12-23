package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.files.FolderWalk
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperRequestHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Save root reads with plain file I/O, for folders in shared storage that the app can read itself. */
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

    private companion object {
        const val BUFFER = 1_048_576
    }
}
