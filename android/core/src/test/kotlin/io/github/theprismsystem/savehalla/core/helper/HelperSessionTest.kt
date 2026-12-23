package io.github.theprismsystem.savehalla.core.helper

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class HelperSessionTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val toHelper = PipedOutputStream()
    private val helperIn = PipedInputStream(toHelper, PIPE)
    private val fromHelper = PipedOutputStream()
    private val appIn = PipedInputStream(fromHelper, PIPE)
    private val session = HelperSession(appIn, toHelper, scope)

    @AfterTest
    fun cleanUp() {
        session.close()
        scope.cancel()
    }

    private fun readRequest(): HelperRequest =
        HelperJson.json.decodeFromString(
            HelperRequest.serializer(),
            requireNotNull(FrameCodec.read(helperIn)).header.decodeToString(),
        )

    private fun reply(
        response: HelperResponse,
        payload: ByteArray = ByteArray(0),
    ) {
        val header = HelperJson.json.encodeToString(HelperResponse.serializer(), response).toByteArray()
        FrameCodec.write(fromHelper, header, payload)
    }

    @Test
    fun awaitGoneReturnsWhenTheHelperHangsUp() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val gone = async { session.awaitGone() }
                fromHelper.close()
                gone.await()
                assertFailsWith<HelperGone> { session.call { Stat(it, "/a") } }
            }
            Unit
        }

    @Test
    fun matchesRepliesById() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val first = async { session.call { Stat(it, "/a") } }
                val firstRequest = scope.async { readRequest() }.await()
                val second = async { session.call { Stat(it, "/b") } }
                val secondRequest = scope.async { readRequest() }.await()
                reply(StatResult(secondRequest.id, FileEntry("/b", false, 2, 0)))
                reply(StatResult(firstRequest.id, FileEntry("/a", false, 1, 0)))
                assertEquals("/a", assertIs<StatResult>(first.await().first).entry?.path)
                assertEquals("/b", assertIs<StatResult>(second.await().first).entry?.path)
            }
        }

    @Test
    fun payloadComesWithTheReply() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val call = async { session.call { Read(it, "/a", 0, 3) } }
                val request = scope.async { readRequest() }.await()
                reply(Data(request.id, eof = true), byteArrayOf(7, 8, 9))
                assertEquals(listOf<Byte>(7, 8, 9), call.await().second.toList())
            }
        }

    @Test
    fun deliversEvents() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val event = HelperEvent(EventType.DIED, "org.dolphinemu.dolphinemu", 42, 5)
                val received = async(start = CoroutineStart.UNDISPATCHED) { session.events.first() }
                scope.launch { reply(EventPush(event = event)) }
                assertEquals(event, received.await())
            }
        }

    @Test
    fun pendingCallFailsWhenStreamCloses() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val call = async { runCatching { session.call { Stat(it, "/a") } } }
                scope.async { readRequest() }.await()
                fromHelper.close()
                assertIs<HelperGone>(call.await().exceptionOrNull())
            }
            Unit
        }

    @Test
    fun callAfterCloseFails() =
        runBlocking {
            session.close()
            assertFailsWith<HelperGone> { session.call { Stat(it, "/a") } }
            Unit
        }

    private companion object {
        const val PIPE = 1 shl 20
        const val TIMEOUT = 5_000L
    }
}
