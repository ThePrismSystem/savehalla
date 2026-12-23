package io.github.theprismsystem.savehalla.core.helper

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.EOFException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FrameTest {
    @Test
    fun roundTripsHeaderAndPayload() {
        val out = ByteArrayOutputStream()
        FrameCodec.write(out, "{\"op\":\"ok\"}".toByteArray(), byteArrayOf(1, 2, 3))
        FrameCodec.write(out, "second".toByteArray())
        val input = ByteArrayInputStream(out.toByteArray())
        val first = requireNotNull(FrameCodec.read(input))
        assertContentEquals("{\"op\":\"ok\"}".toByteArray(), first.header)
        assertContentEquals(byteArrayOf(1, 2, 3), first.payload)
        val second = requireNotNull(FrameCodec.read(input))
        assertContentEquals("second".toByteArray(), second.header)
        assertContentEquals(ByteArray(0), second.payload)
    }

    @Test
    fun returnsNullAtEndOfStream() {
        assertNull(FrameCodec.read(ByteArrayInputStream(ByteArray(0))))
    }

    @Test
    fun truncatedFrameIsAnError() {
        val out = ByteArrayOutputStream()
        FrameCodec.write(out, "header".toByteArray(), byteArrayOf(1, 2, 3))
        val cut = out.toByteArray().copyOf(out.size() - 1)
        assertFailsWith<EOFException> { FrameCodec.read(ByteArrayInputStream(cut)) }
    }

    @Test
    fun rejectsOversizedHeader() {
        val bytes = ByteArrayOutputStream().also { DataOutputStream(it).writeInt(FrameCodec.MAX_HEADER + 1) }
        assertFailsWith<FrameTooLarge> { FrameCodec.read(ByteArrayInputStream(bytes.toByteArray())) }
    }

    @Test
    fun rejectsOversizedPayload() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).apply {
            writeInt(2)
            write("{}".toByteArray())
            writeInt(FrameCodec.MAX_PAYLOAD + 1)
        }
        assertFailsWith<FrameTooLarge> { FrameCodec.read(ByteArrayInputStream(bytes.toByteArray())) }
    }

    @Test
    fun writeRefusesOversizedPayload() {
        assertFailsWith<FrameTooLarge> {
            FrameCodec.write(ByteArrayOutputStream(), "{}".toByteArray(), ByteArray(FrameCodec.MAX_PAYLOAD + 1))
        }
    }
}
