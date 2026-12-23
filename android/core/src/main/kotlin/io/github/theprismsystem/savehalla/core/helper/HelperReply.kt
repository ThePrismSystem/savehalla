package io.github.theprismsystem.savehalla.core.helper

import java.io.OutputStream

/** How the helper sends an answer to the app. */
object HelperReply {
    /** An answer too large for a frame goes as a failure, so the app isn't left waiting for it. */
    fun write(
        out: OutputStream,
        response: HelperResponse,
        payload: ByteArray,
    ) {
        val header = encode(response)
        if (header.size > FrameCodec.MAX_HEADER || payload.size > FrameCodec.MAX_PAYLOAD) {
            val failure = Failure(response.id, FailureCode.IO, "The answer is too large to send (${header.size} bytes)")
            FrameCodec.write(out, encode(failure))
        } else {
            FrameCodec.write(out, header, payload)
        }
    }

    private fun encode(response: HelperResponse): ByteArray =
        HelperJson.json.encodeToString(HelperResponse.serializer(), response).encodeToByteArray()
}
