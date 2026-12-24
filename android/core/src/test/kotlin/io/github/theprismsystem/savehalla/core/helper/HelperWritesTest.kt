package io.github.theprismsystem.savehalla.core.helper

import kotlinx.coroutines.test.runTest
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HelperWritesTest {
    private val sent = mutableListOf<Pair<WriteFile, Int>>()

    private suspend fun send(
        size: Int,
        mtimeMs: Long? = null,
        answer: (Long) -> HelperResponse = { Ok(it) },
    ) {
        val input = ByteArrayInputStream(ByteArray(size))
        HelperWrites.send("/data/data/org.pkg/files/save.bin", { input.read(it) }, mtimeMs) { payload, build ->
            val request = build(sent.size.toLong()) as WriteFile
            sent += request to payload.size
            answer(request.id)
        }
    }

    @Test
    fun smallFileGoesInOnePart() =
        runTest {
            send(5)
            assertEquals(listOf(WriteFile(0, "/data/data/org.pkg/files/save.bin", 0, true) to 5), sent)
        }

    @Test
    fun theFilesTimeGoesWithTheLastPart() =
        runTest {
            send(FrameCodec.MAX_PAYLOAD + 1, mtimeMs = 1234)
            assertEquals(listOf(null, 1234L), sent.map { it.first.mtimeMs })
        }

    @Test
    fun emptyFileIsOneEmptyPart() =
        runTest {
            send(0)
            assertEquals(listOf(WriteFile(0, "/data/data/org.pkg/files/save.bin", 0, true) to 0), sent)
        }

    @Test
    fun largeFileGoesInPartsAndOnlyTheLastIsLast() =
        runTest {
            val max = FrameCodec.MAX_PAYLOAD
            send(max * 2 + 5)
            assertEquals(listOf(0L, max.toLong(), max * 2L), sent.map { it.first.offset })
            assertEquals(listOf(false, false, true), sent.map { it.first.last })
            assertEquals(listOf(max, max, 5), sent.map { it.second })
        }

    @Test
    fun refusedPartThrows() =
        runTest {
            val error =
                assertFailsWith<IOException> {
                    send(5) { id -> Failure(id, FailureCode.REJECTED_PATH, "outside") }
                }
            assertEquals("REJECTED_PATH: outside", error.message)
        }

    @Test
    fun unexpectedAnswerThrows() =
        runTest {
            assertFailsWith<IOException> { send(5) { id -> Text(id, null) } }
        }
}
