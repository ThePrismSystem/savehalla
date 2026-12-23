package io.github.theprismsystem.savehalla.core.helper

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HelperReplyTest {
    private fun sent(
        response: HelperResponse,
        payload: ByteArray = ByteArray(0),
    ): Pair<HelperResponse, ByteArray> {
        val out = ByteArrayOutputStream()
        HelperReply.write(out, response, payload)
        val frame = requireNotNull(FrameCodec.read(ByteArrayInputStream(out.toByteArray())))
        return HelperJson.json.decodeFromString(HelperResponse.serializer(), frame.header.decodeToString()) to
            frame.payload
    }

    @Test
    fun answerGoesAsItIs() {
        val (response, payload) = sent(Data(3, eof = true), byteArrayOf(1, 2))
        assertEquals(Data(3, eof = true), response)
        assertEquals(listOf<Byte>(1, 2), payload.toList())
    }

    @Test
    fun answerTooLargeForAFrameGoesAsAFailure() {
        val (response, payload) = sent(Text(5, "x".repeat(FrameCodec.MAX_HEADER)))
        val failure = assertIs<Failure>(response)
        assertEquals(5, failure.id)
        assertEquals(FailureCode.IO, failure.code)
        assertEquals(0, payload.size)
    }

    @Test
    fun largestTextFileFitsInAFrame() {
        val text = "\"\n".repeat(HelperRequestHandler.MAX_TEXT / 2)
        assertIs<Text>(sent(Text(6, text)).first)
    }
}
