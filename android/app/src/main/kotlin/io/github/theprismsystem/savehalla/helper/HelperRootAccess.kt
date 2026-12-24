package io.github.theprismsystem.savehalla.helper

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.Data
import io.github.theprismsystem.savehalla.core.helper.Entries
import io.github.theprismsystem.savehalla.core.helper.Failure
import io.github.theprismsystem.savehalla.core.helper.FailureCode
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperWrites
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.Read
import io.github.theprismsystem.savehalla.core.helper.ReadText
import io.github.theprismsystem.savehalla.core.helper.RemoveFile
import io.github.theprismsystem.savehalla.core.helper.Stat
import io.github.theprismsystem.savehalla.core.helper.StatResult
import io.github.theprismsystem.savehalla.core.helper.Text
import io.github.theprismsystem.savehalla.core.helper.Walk
import io.github.theprismsystem.savehalla.core.helper.describe
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Save root reads and writes through the root helper, which can open emulators' private folders. */
@DeviceOnly
class HelperRootAccess(
    private val session: HelperSession,
) : SaveRootAccess {
    /** Throws when the helper can't tell, so a folder it may not read never passes for a missing one. */
    override suspend fun exists(path: String): Boolean =
        when (val response = session.call { Stat(it, path) }.first) {
            is StatResult -> response.entry != null
            is Failure -> if (response.code == FailureCode.NOT_FOUND) false else throw IOException(response.describe())
            else -> throw IOException(response.describe())
        }

    /** Null for a missing or oversized file; throws when the helper couldn't read it. */
    override suspend fun readText(path: String): String? =
        when (val response = session.call { ReadText(it, path) }.first) {
            is Text -> response.text
            is Failure ->
                if (response.code == FailureCode.NOT_FOUND || response.code == FailureCode.BAD_REQUEST) {
                    null
                } else {
                    throw IOException(response.describe())
                }
            else -> throw IOException(response.describe())
        }

    override suspend fun walk(
        root: String,
        maxDepth: Int,
    ): List<FileEntry>? =
        when (val response = session.call { Walk(it, root, maxDepth) }.first) {
            is Entries -> response.entries
            is Failure -> if (response.code == FailureCode.NOT_FOUND) null else throw IOException(response.describe())
            else -> throw IOException(response.describe())
        }

    override suspend fun copy(
        path: String,
        into: File,
    ) {
        into.outputStream().use { out -> chunks(path) { out.write(it) } }
    }

    override suspend fun sha256(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        chunks(path) { digest.update(it) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    override suspend fun write(
        path: String,
        from: File,
    ) {
        from.inputStream().use { input ->
            HelperWrites.send(path, { input.read(it) }, null) { payload, build -> session.call(payload, build).first }
        }
    }

    override suspend fun remove(path: String) {
        val response = session.call { RemoveFile(it, path) }.first
        if (response !is Ok) throw IOException(response.describe())
    }

    /** Reads the file a megabyte at a time. */
    private suspend fun chunks(
        path: String,
        consume: (ByteArray) -> Unit,
    ) {
        var position = 0L
        var done = false
        while (!done) {
            val (response, bytes) = session.call { Read(it, path, position, FrameCodec.MAX_PAYLOAD) }
            if (response !is Data) throw IOException(response.describe())
            consume(bytes)
            position += bytes.size
            done = response.eof || bytes.isEmpty()
        }
    }
}
