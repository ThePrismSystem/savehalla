package io.github.theprismsystem.savehalla.core.fuzz

import io.github.theprismsystem.savehalla.core.helper.FrameCodec
import io.github.theprismsystem.savehalla.core.helper.HelperJson
import io.github.theprismsystem.savehalla.core.helper.HelperRequest
import io.github.theprismsystem.savehalla.core.helper.HelperResponse
import kotlinx.serialization.SerializationException
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Jazzer's target for the root helper's socket. It reads any bytes as frames, and decodes them as
 * the helper decodes a request and the app decodes an answer. Each catches only what its reader
 * handles, so anything else thrown is a crash Jazzer reports.
 */
object HelperFrameFuzzer {
    @JvmStatic
    fun fuzzerTestOneInput(input: ByteArray) {
        val stream = ByteArrayInputStream(input)
        while (true) {
            val frame =
                try {
                    FrameCodec.read(stream) ?: return
                } catch (_: IOException) {
                    return
                }
            val header = frame.header.decodeToString()
            try {
                HelperJson.json.decodeFromString(HelperRequest.serializer(), header)
            } catch (_: SerializationException) {
                // The helper answers with the request's own id.
                HelperJson.idOf(header)
            }
            try {
                HelperJson.json.decodeFromString(HelperResponse.serializer(), header)
            } catch (_: SerializationException) {
                // The app treats such a helper as gone.
            }
        }
    }
}
