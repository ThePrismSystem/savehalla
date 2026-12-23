package io.github.theprismsystem.savehalla.core.helper

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One message between the app and the helper: a JSON header and raw bytes (file data) after it. */
class Frame(
    val header: ByteArray,
    val payload: ByteArray,
)

class FrameTooLarge(
    message: String,
) : IOException(message)

/** Each part is a big-endian 32-bit length followed by that many bytes: the header, then the payload. */
object FrameCodec {
    /** Room for a full walk and for the largest text file even if every character needs escaping. */
    const val MAX_HEADER = 8 * 1_048_576
    const val MAX_PAYLOAD = 1_048_576

    fun write(
        out: OutputStream,
        header: ByteArray,
        payload: ByteArray = ByteArray(0),
    ) {
        check(header.size, MAX_HEADER, "header")
        check(payload.size, MAX_PAYLOAD, "payload")
        val data = DataOutputStream(out)
        data.writeInt(header.size)
        data.write(header)
        data.writeInt(payload.size)
        data.write(payload)
        data.flush()
    }

    /** The next frame, or null when the stream ends cleanly between frames. */
    fun read(input: InputStream): Frame? {
        val data = DataInputStream(input)
        val headerSize =
            try {
                data.readInt()
            } catch (_: EOFException) {
                return null
            }
        check(headerSize, MAX_HEADER, "header")
        val header = ByteArray(headerSize).also(data::readFully)
        val payloadSize = data.readInt()
        check(payloadSize, MAX_PAYLOAD, "payload")
        return Frame(header, ByteArray(payloadSize).also(data::readFully))
    }

    private fun check(
        size: Int,
        limit: Int,
        part: String,
    ) {
        if (size < 0 || size > limit) throw FrameTooLarge("A $part of $size bytes is over the limit of $limit")
    }
}
