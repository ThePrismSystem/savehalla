package io.github.theprismsystem.savehalla.core.helper

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class HelperReadsTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val toHelper = PipedOutputStream()
    private val helperIn = PipedInputStream(toHelper, PIPE)
    private val fromHelper = PipedOutputStream()
    private val session = HelperSession(PipedInputStream(fromHelper, PIPE), toHelper, scope)

    @AfterTest
    fun cleanUp() {
        session.close()
        scope.cancel()
    }

    /** Answers the next request, a read, with [answer] made from it. */
    private fun answerRead(answer: (Read) -> Pair<HelperResponse, ByteArray>) =
        answerNext { answer(assertIs<Read>(it)) }

    /** Answers the question every reading starts with: the file has [size] bytes, or is missing for null. */
    private fun answerSize(size: Long?) =
        answerNext { request ->
            val entry = size?.let { FileEntry("/save.gci", false, it, 1) }
            StatResult(assertIs<Stat>(request).id, entry) to ByteArray(0)
        }

    private fun answerNext(answer: (HelperRequest) -> Pair<HelperResponse, ByteArray>) {
        val request =
            HelperJson.json.decodeFromString(
                HelperRequest.serializer(),
                requireNotNull(FrameCodec.read(helperIn)).header.decodeToString(),
            )
        val (response, payload) = answer(request)
        FrameCodec.write(
            fromHelper,
            HelperJson.json.encodeToString(HelperResponse.serializer(), response).toByteArray(),
            payload,
        )
    }

    @Test
    fun readsPiecesUntilTheFileEnds() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val pieces = mutableListOf<String>()
                val reading = scope.async { session.readChunks("/save.gci") { pieces += it.decodeToString() } }
                answerSize(FIVE)
                answerRead {
                    assertEquals(0, it.offset)
                    Data(it.id, eof = false) to "abc".toByteArray()
                }
                answerRead {
                    assertEquals(3, it.offset)
                    Data(it.id, eof = true) to "de".toByteArray()
                }
                reading.await()
                assertEquals(listOf("abc", "de"), pieces)
            }
        }

    @Test
    fun aFailedReadThrows() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val reading = scope.async { session.readChunks("/save.gci") {} }
                answerSize(null)
                answerRead { Failure(it.id, FailureCode.NOT_FOUND, "/save.gci doesn't exist") to ByteArray(0) }
                assertEquals(
                    "NOT_FOUND: /save.gci doesn't exist",
                    assertFailsWith<IOException> { reading.await() }.message,
                )
            }
        }

    @Test
    fun aFileCutShortBetweenPiecesThrows() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val reading = scope.async { session.readChunks("/save.gci") {} }
                answerSize(FIVE)
                answerRead { Data(it.id, eof = false) to "abc".toByteArray() }
                answerRead { Data(it.id, eof = true) to ByteArray(0) }
                assertEquals(
                    "/save.gci changed while it was read",
                    assertFailsWith<IOException> { reading.await() }.message,
                )
            }
        }

    @Test
    fun missingIsNullAndAnythingElseThrows() {
        assertEquals(null, missingOrThrow(Failure(1, FailureCode.NOT_FOUND, "gone")))
        assertFailsWith<IOException> { missingOrThrow(Failure(1, FailureCode.IO, "broken")) }
        assertFailsWith<IOException> { missingOrThrow(Ok(1)) }
    }

    private companion object {
        const val PIPE = 1 shl 16
        const val FIVE = 5L
        const val TIMEOUT = 5_000L
    }
}
