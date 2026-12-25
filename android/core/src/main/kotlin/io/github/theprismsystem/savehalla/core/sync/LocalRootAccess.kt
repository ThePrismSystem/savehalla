package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.files.FolderWalk
import io.github.theprismsystem.savehalla.core.files.Walked
import io.github.theprismsystem.savehalla.core.helper.HelperFileWriter
import io.github.theprismsystem.savehalla.core.helper.HelperRequestHandler
import io.github.theprismsystem.savehalla.core.helper.settle
import io.github.theprismsystem.savehalla.core.library.FileHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/** Save root reads and writes with plain file I/O, for folders in shared storage the app can reach itself. */
class LocalRootAccess(
    private val volumes: () -> List<String> = { emptyList() },
    private val finish: (part: FileChannel, path: File, mtimeMs: Long?) -> Unit = ::settle,
) : SaveRootAccess {
    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) { present(path) }

    override suspend fun readText(path: String): String? =
        withContext(Dispatchers.IO) {
            val file = File(path).takeIf { present(path) && it.isFile }
            if (file != null && file.length() > HelperRequestHandler.MAX_TEXT) throw FileTooLarge(path)
            file?.readText()
        }

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): Walked? =
        withContext(Dispatchers.IO) {
            File(root).takeIf { present(root) && it.isDirectory }?.let { FolderWalk.walk(it, maxDepth) }
        }

    /**
     * Whether [path] is there. Without All files access, or under a folder the app can't open, Java
     * can tell neither that it is nor that it isn't; that throws, so it never passes for missing.
     */
    private fun present(path: String): Boolean {
        val file = File(path).toPath()
        return when {
            Files.exists(file) -> true
            Files.notExists(file) -> false
            else -> throw IOException("Can't read $path")
        }
    }

    override suspend fun copy(
        path: String,
        into: File,
    ) {
        withContext(Dispatchers.IO) { File(path).copyTo(into, overwrite = true) }
    }

    override suspend fun sha256(path: String): String = withContext(Dispatchers.IO) { FileHasher.sha256(File(path)) }

    override suspend fun write(
        path: String,
        from: File,
    ) {
        withContext(Dispatchers.IO) {
            val target = File(path)
            target.parentFile.mkdirs()
            val part = File(path + HelperFileWriter.PART_SUFFIX)
            try {
                FileChannel.open(part.toPath(), PART_OPTIONS).use { channel ->
                    from.inputStream().use { it.copyTo(Channels.newOutputStream(channel)) }
                    finish(channel, part, null)
                }
                Files.move(
                    part.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } finally {
                // Only there still when the write failed.
                part.delete()
            }
        }
    }

    override suspend fun cards(): List<String> = volumes()

    override suspend fun remove(path: String) {
        withContext(Dispatchers.IO) { Files.delete(File(path).toPath()) }
    }

    private companion object {
        val PART_OPTIONS =
            setOf(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
    }
}
