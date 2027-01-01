package io.github.theprismsystem.savehalla.files

import com.nendo.sigil.SigilFileEntry
import com.nendo.sigil.SigilFolderFileAccess
import com.nendo.sigil.SigilPartFileAccess
import com.nendo.sigil.SigilReadable
import com.nendo.sigil.SigilStreamFileAccess
import io.github.theprismsystem.savehalla.core.helper.BlockReads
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
import io.github.theprismsystem.savehalla.core.helper.WriteAt
import io.github.theprismsystem.savehalla.core.helper.describe
import io.github.theprismsystem.savehalla.core.helper.missingOrThrow
import io.github.theprismsystem.savehalla.core.helper.readChunks
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Lets sigil read emulator folders through the root helper. Sigil calls it on an I/O thread and
 * expects blocking calls. A missing file or folder is null. Anything else that goes wrong throws,
 * so a backup fails and never leaves a file out. Writes go to the helper in parts and replace the
 * file whole.
 */
class RootFileAccess(
    private val session: HelperSession,
) : SigilStreamFileAccess,
    SigilFolderFileAccess,
    SigilPartFileAccess,
    TimedFileAccess {
    override fun list(
        root: String,
        path: String,
    ): List<SigilFileEntry>? =
        when (val response = session.ask { ListDir(it, join(root, path)) }.first) {
            is Entries -> response.entries.map { SigilFileEntry(it.path, it.isDirectory) }
            else -> missingOrThrow(response)
        }

    override fun read(
        root: String,
        path: String,
    ): ByteArray? {
        if (open(root, path) == null) return null
        val out = ByteArrayOutputStream()
        runBlocking { session.readChunks(join(root, path)) { out.write(it) } }
        return out.toByteArray()
    }

    override fun open(
        root: String,
        path: String,
    ): SigilReadable? {
        val full = join(root, path)
        return when (val response = session.ask { Stat(it, full) }.first) {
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
        when (val response = session.ask { Stat(it, join(root, path)) }.first) {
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

    override fun writeAt(
        root: String,
        path: String,
        offset: Long,
        data: ByteArray,
    ): Boolean {
        val full = join(root, path)
        for (start in data.indices step FrameCodec.MAX_PAYLOAD) {
            val part = data.copyOfRange(start, minOf(data.size, start + FrameCodec.MAX_PAYLOAD))
            val response = session.ask(part) { WriteAt(it, full, offset + start) }.first
            if (response !is Ok) throw IOException(response.describe())
        }
        return true
    }

    /** True when the file was there and is gone, false when it wasn't there. */
    override fun remove(
        root: String,
        path: String,
    ): Boolean =
        when (val response = session.ask { RemoveFile(it, join(root, path)) }.first) {
            is Ok -> true
            else -> missingOrThrow(response) ?: false
        }

    override fun makeFolder(
        root: String,
        path: String,
    ): Boolean {
        val response = session.ask { MakeFolder(it, join(root, path)) }.first
        if (response !is Ok) throw IOException(response.describe())
        return true
    }

    private inner class HelperReadable(
        private val path: String,
        override val size: Long,
    ) : SigilReadable {
        private val blocks = BlockReads(path, size, ::fetch)

        override fun read(
            position: Long,
            buffer: ByteArray,
            offset: Int,
            length: Int,
        ): Int = blocks.read(position, buffer, offset, length)

        /** As much of the range as the file holds. One helper read can give less than it was asked for. */
        private fun fetch(
            position: Long,
            length: Int,
        ): ByteArray {
            val out = ByteArrayOutputStream(length)
            var ended = false
            while (out.size() < length && !ended) {
                val (response, bytes) = session.ask { Read(it, path, position + out.size(), length - out.size()) }
                if (response !is Data) throw IOException(response.describe())
                out.write(bytes)
                ended = response.eof || bytes.isEmpty()
            }
            return out.toByteArray()
        }

        override fun close() = Unit
    }
}

private fun HelperSession.ask(
    payload: ByteArray = ByteArray(0),
    build: (Long) -> HelperRequest,
): Pair<HelperResponse, ByteArray> = runBlocking { call(payload, build = build) }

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
