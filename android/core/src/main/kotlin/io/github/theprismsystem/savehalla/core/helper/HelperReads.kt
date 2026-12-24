package io.github.theprismsystem.savehalla.core.helper

import java.io.IOException

/** Reads [path] through the helper a frame at a time, handing each piece to [consume], until the file ends. */
suspend fun HelperSession.readChunks(
    path: String,
    consume: (ByteArray) -> Unit,
) {
    var position = 0L
    do {
        val (response, bytes) = call { Read(it, path, position, FrameCodec.MAX_PAYLOAD) }
        if (response !is Data) throw IOException(response.describe())
        consume(bytes)
        position += bytes.size
    } while (!response.eof && bytes.isNotEmpty())
}
