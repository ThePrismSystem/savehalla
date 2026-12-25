package io.github.theprismsystem.savehalla.core.helper

import java.io.IOException

/**
 * Reads [path] through the helper a frame at a time, handing each piece to [consume], until the file
 * ends. Throws when it ends short of the size it had at first: it was cut or rewritten meanwhile.
 */
suspend fun HelperSession.readChunks(
    path: String,
    consume: (ByteArray) -> Unit,
) {
    val size = (call { Stat(it, path) }.first as? StatResult)?.entry?.size ?: 0
    var position = 0L
    do {
        val (response, bytes) = call { Read(it, path, position, FrameCodec.MAX_PAYLOAD) }
        if (response !is Data) throw IOException(response.describe())
        consume(bytes)
        position += bytes.size
    } while (!response.eof && bytes.isNotEmpty())
    if (position < size) throw IOException("$path changed while it was read")
}
