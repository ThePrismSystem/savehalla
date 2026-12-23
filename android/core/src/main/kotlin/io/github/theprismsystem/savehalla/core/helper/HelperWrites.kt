package io.github.theprismsystem.savehalla.core.helper

import java.io.IOException

/** Sends a file to the helper as [WriteFile] parts no larger than a frame's payload. */
object HelperWrites {
    /**
     * Writes [path] with the bytes [read] gives: it fills a buffer and returns how many bytes it
     * put there, or -1 at the end. With [mtimeMs], the file gets that time. [call] sends one
     * request with its payload and returns the answer. Throws [IOException] when the helper
     * refuses a part.
     */
    suspend fun send(
        path: String,
        read: (ByteArray) -> Int,
        mtimeMs: Long? = null,
        call: suspend (ByteArray, (Long) -> HelperRequest) -> HelperResponse,
    ) {
        var offset = 0L
        var current = chunk(read) ?: ByteArray(0)
        while (true) {
            val next = chunk(read)
            val start = offset
            val response = call(current) { WriteFile(it, path, start, next == null, mtimeMs.takeIf { next == null }) }
            if (response !is Ok) throw IOException(response.describe())
            if (next == null) return
            offset += current.size
            current = next
        }
    }

    private fun chunk(read: (ByteArray) -> Int): ByteArray? {
        val buffer = ByteArray(FrameCodec.MAX_PAYLOAD)
        val count = read(buffer)
        return if (count < 0) null else buffer.copyOf(count)
    }
}
