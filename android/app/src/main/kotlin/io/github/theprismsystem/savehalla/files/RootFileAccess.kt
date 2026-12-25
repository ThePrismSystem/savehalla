package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.SigilFileEntry
import com.nendo.sigil.SigilFolderFileAccess
import com.nendo.sigil.SigilReadable
import com.nendo.sigil.SigilStreamFileAccess
import io.github.theprismsystem.savehalla.core.helper.Data
import io.github.theprismsystem.savehalla.core.helper.Entries
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import io.github.theprismsystem.savehalla.core.helper.HelperResponse
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperWrites
import io.github.theprismsystem.savehalla.core.helper.ListDir
import io.github.theprismsystem.savehalla.core.helper.MakeFolder
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.Read
import io.github.theprismsystem.savehalla.core.helper.RemoveFile
import io.github.theprismsystem.savehalla.core.helper.Stat
import io.github.theprismsystem.savehalla.core.helper.StatResult
import io.github.theprismsystem.savehalla.core.helper.describe
import io.github.theprismsystem.savehalla.core.helper.missingOrThrow
import io.github.theprismsystem.savehalla.core.helper.readChunks
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Lets sigil read emulator folders through the root helper. Sigil calls it on an I/O thread and
 * expects blocking calls. A missing file or folder is null; anything else that goes wrong throws,
 * so a backup fails rather than leaving a file out. Writes go to the helper in parts and replace the file whole.
 */
class RootFileAccess(
    private val session: HelperSession,
) : SigilStreamFileAccess,
    SigilFolderFileAccess,
    TimedFileAccess {
    override fun list(
        root: String,
        path: String,
    ): List<SigilFileEntry>? =
        when (val response = call { ListDir(it, join(root, path)) }.first) {
            is Entries -> response.entries.map { SigilFileEntry(it.path, it.isDirectory) }
            else -> missingOrThrow(response)
        }

    override fun read(
        root: String,
        path: String,
    ): ByteArray? {
        val size = open(root, path)?.size ?: return null
        val out = ByteArrayOutputStream()
        runBlocking { session.readChunks(join(root, path)) { out.write(it) } }
        // Ending short of the size it had a moment ago, the file was cut or rewritten meanwhile.
        if (out.size() < size) throw IOException("$path changed while it was read")
        return out.toByteArray()
    }

    override fun open(
        root: String,
        path: String,
    ): SigilReadable? {
        val full = join(root, path)
        return when (val response = call { Stat(it, full) }.first) {
            is StatResult -> response.entry?.takeUnless { it.isDirectory }?.let { HelperReadable(full, it.size) }
            else -> missingOrThrow(response)
        }
    }

    override fun write(
        root: String,
        path: String,
        data: ByteArray,
    ): Boolean {
        val input = data.inputStream()
        session.send(join(root, path)) { input.read(it) }
        return true
    }

    override fun write(
        root: String,
        path: String,
        data: ByteArray,
        mtimeMs: Long,
    ): Boolean {
        val input = data.inputStream()
        session.send(join(root, path), mtimeMs) { input.read(it) }
        return true
    }

    override fun mtime(
        root: String,
        path: String,
    ): Long? =
        when (val response = call { Stat(it, join(root, path)) }.first) {
            is StatResult -> response.entry?.takeUnless { it.isDirectory }?.mtimeMs
            else -> missingOrThrow(response)
        }

    override fun writeFrom(
        root: String,
        path: String,
        source: SigilReadable,
    ): Boolean {
        var position = 0L
        session.send(join(root, path)) { buffer ->
            source.read(position, buffer, 0, buffer.size).also { if (it > 0) position += it }
        }
        return true
    }

    /** True when the file was there and is gone, false when it wasn't there. */
    override fun remove(
        root: String,
        path: String,
    ): Boolean =
        when (val response = call { RemoveFile(it, join(root, path)) }.first) {
            is Ok -> true
            else -> missingOrThrow(response) ?: false
        }

    override fun makeFolder(
        root: String,
        path: String,
    ): Boolean {
        val response = call { MakeFolder(it, join(root, path)) }.first
        if (response !is Ok) throw IOException(response.describe())
        return true
    }

    private inner class HelperReadable(
        private val path: String,
        override val size: Long,
    ) : SigilReadable {
        /** Fills as much of the range as the file holds, one helper read per megabyte. */
        override fun read(
            position: Long,
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            if (position >= size) return -1
            var filled = 0
            var ended = false
            while (filled < length && !ended) {
                val want = minOf(length - filled, FrameCodec.MAX_PAYLOAD)
                val (response, bytes) = call { Read(it, path, position + filled, want) }
                if (response !is Data) throw IOException(response.describe())
                bytes.copyInto(buffer, offset + filled)
                filled += bytes.size
                ended = response.eof || bytes.isEmpty()
            }
            // Ending short of the size it had when opened, the file was cut or rewritten meanwhile.
            if (filled < length && position + filled < size) throw IOException("$path changed while it was read")
            return filled
        }

        override fun close() = Unit
    }

    private fun call(build: (Long) -> HelperRequest): Pair<HelperResponse, ByteArray> =
        runBlocking { session.call(build = build) }
}

/** Writes what [read] gives to [path] in parts. */
private fun HelperSession.send(
    path: String,
    mtimeMs: Long? = null,
    read: (ByteArray) -> Int,
) = runBlocking {
    HelperWrites.send(path, read, mtimeMs) { payload, build -> call(payload, build = build).first }
}

/** The full path of [path] in [root]. */
internal fun join(
    root: String,
    path: String,
): String = if (path.isEmpty()) root else root.trimEnd('/') + "/" + path.trimStart('/')
