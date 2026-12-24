package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.SigilFileEntry
import com.nendo.sigil.SigilReadable
import com.nendo.sigil.SigilStreamFileAccess
import io.github.theprismsystem.savehalla.core.helper.Data
import io.github.theprismsystem.savehalla.core.helper.Entries
import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FailureCode
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import io.github.theprismsystem.savehalla.core.helper.HelperResponse
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperWrites
import io.github.theprismsystem.savehalla.core.helper.ListDir
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.Read
import io.github.theprismsystem.savehalla.core.helper.RemoveFile
import io.github.theprismsystem.savehalla.core.helper.Stat
import io.github.theprismsystem.savehalla.core.helper.StatResult
import io.github.theprismsystem.savehalla.core.helper.describe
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
        val readable = open(root, path) ?: return null
        return readable.use {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(FrameCodec.MAX_PAYLOAD)
            var position = 0L
            while (true) {
                val count = it.read(position, buffer, 0, buffer.size)
                if (count < 0) break
                out.write(buffer, 0, count)
                position += count
            }
            out.toByteArray()
        }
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
        send(join(root, path)) { input.read(it) }
        return true
    }

    override fun write(
        root: String,
        path: String,
        data: ByteArray,
        mtimeMs: Long,
    ): Boolean {
        val input = data.inputStream()
        send(join(root, path), mtimeMs) { input.read(it) }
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
        send(join(root, path)) { buffer ->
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

    private fun send(
        path: String,
        mtimeMs: Long? = null,
        read: (ByteArray) -> Int,
    ) = runBlocking { HelperWrites.send(path, read, mtimeMs) { payload, build -> session.call(payload, build).first } }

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
            while (filled < length) {
                val want = minOf(length - filled, FrameCodec.MAX_PAYLOAD)
                val (response, bytes) = call { Read(it, path, position + filled, want) }
                if (response !is Data) throw IOException(response.describe())
                bytes.copyInto(buffer, offset + filled)
                filled += bytes.size
                if (response.eof || bytes.isEmpty()) break
            }
            return filled
        }

        override fun close() = Unit
    }

    private fun call(build: (Long) -> HelperRequest): Pair<HelperResponse, ByteArray> =
        runBlocking { session.call(build = build) }
}

private fun missingOrThrow(response: HelperResponse): Nothing? =
    if (response is Failure &&
        response.code == FailureCode.NOT_FOUND
    ) {
        null
    } else {
        throw IOException(response.describe())
    }

private fun join(
    root: String,
    path: String,
): String = if (path.isEmpty()) root else root.trimEnd('/') + "/" + path.trimStart('/')
