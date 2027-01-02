package io.github.theprismsystem.savehalla.core.helper

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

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

    /** The app and the reader close at the same moment, and one takes the last call while the other looks for it. */
    @Test
    fun closingTwiceAtOnceFailsNeither() =
        runBlocking {
            repeat(CLOSES) {
                val closing = HelperSession(NeverEnds(), OutputStream.nullOutputStream(), scope)
                val call =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        assertFailsWith<HelperUnavailable> { closing.call { Running(it) } }
                    }
                val ready = AtomicInteger()
                val closers =
                    List(2) {
                        async(Dispatchers.IO) {
                            ready.incrementAndGet()
                            while (ready.get() < 2) Thread.onSpinWait()
                            closing.close()
                        }
                    }
                closers.awaitAll()
                call.await()
            }
        }

    /** A connection the helper says nothing on until it's closed. */
    private class NeverEnds : InputStream() {
        private val closed = CountDownLatch(1)

        override fun read(): Int = (-1).also { closed.await() }

        override fun close() = closed.countDown()
    }

    @Test
    fun callTimesOut() =
        runBlocking {
            // Bounded, so a call that never times out fails this test instead of hanging it.
            withTimeout(TIMEOUT) {
                // An answered call first. The time to load the code for one would count as a stuck write.
                val answered = async(Dispatchers.IO) { session.call { Stat(it, "/x") } }
                reply(Ok(readRequest().id))
                answered.await()
                assertFailsWith<HelperTimeout> { session.call(timeoutMs = 1_000) { Stat(it, "/x") } }
            }
            // A call the helper never answered doesn't end the session.
            assertFalse(session.isGone)
        }

    @Test
    fun helperThatStopsReadingEndsTheCall() =
        runBlocking {
            val quiet = PipedOutputStream()
            val output = StuckOutput()
            val stalled = HelperSession(PipedInputStream(quiet, PIPE), output, scope)
            try {
                assertFailsWith<IOException> { stalled.call(timeoutMs = 200) { Stat(it, "/x") } }
                // The session hung up to end the write, so later calls fail at once instead of queueing behind it.
                assertTrue(output.hungUp, "the write held the call until it gave up")
                assertTrue(stalled.isGone)
            } finally {
                stalled.close()
                quiet.close()
            }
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
    fun isGoneOnceTheHelperHangsUp() =
        runBlocking {
            withTimeout(TIMEOUT) {
                assertFalse(session.isGone)
                fromHelper.close()
                session.awaitGone()
                assertTrue(session.isGone)
            }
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
    fun eventsPastTheBufferDropTheOldest() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val seen = CopyOnWriteArrayList<Int>()
                val gate = CompletableDeferred<Unit>()
                // Undispatched, so it is listening before the first event goes out.
                val collector =
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        session.events.collect { event ->
                            seen += event.pid
                            // A slow listener: it takes the first event, then stops until the rest are in.
                            if (seen.size == 1) gate.await()
                        }
                    }
                reply(EventPush(event = HelperEvent(EventType.STARTED, PKG, 0, 0)))
                while (seen.isEmpty()) delay(POLL_MS)
                (1..MANY_EVENTS).forEach { reply(EventPush(event = HelperEvent(EventType.STARTED, PKG, it, 0))) }
                // An answer after the events comes once the session has read them all.
                // On another thread: this one blocks reading the request.
                val answered = scope.async { session.call { Stat(it, "/x") } }
                readRequest()
                reply(StatResult(1, null))
                answered.await()
                gate.complete(Unit)
                while (seen.last() != MANY_EVENTS) delay(POLL_MS)
                collector.cancel()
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
    fun closeEndsTheReaderThroughTheTransport() =
        runBlocking {
            val quiet = QuietStream()
            val quietSession = HelperSession(quiet, OutputStream.nullOutputStream(), scope, onClose = quiet::shutDown)
            try {
                assertTrue(quiet.reading.await(TIMEOUT, TimeUnit.MILLISECONDS), "the reader never started")
                quietSession.close()
                withTimeout(TIMEOUT) { quietSession.awaitGone() }
            } finally {
                quiet.shutDown()
            }
            Unit
        }

    /**
     * Like a local socket's stream on Android: closing it doesn't wake a read blocked on it.
     * Shutting the socket down does.
     */
    private class QuietStream : InputStream() {
        val reading = CountDownLatch(1)
        private val down = CountDownLatch(1)

        override fun read(): Int {
            reading.countDown()
            down.await()
            return -1
        }

        override fun close() = Unit

        fun shutDown() = down.countDown()
    }

    @Test
    fun callFailsWhenTheHelperStopsReading() =
        runBlocking {
            helperIn.close()
            assertFailsWith<HelperGone> { session.call { Stat(it, "/a") } }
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
        const val CLOSES = 3_000
        const val MANY_EVENTS = 300
        const val POLL_MS = 10L
        const val PKG = "org.dolphinemu.dolphinemu"
        const val PIPE = 1 shl 20
        const val TIMEOUT = 30_000L
    }

    @Test
    fun seesSendsOnlyARunningRequest() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val seen = async(Dispatchers.IO) { session.sees("org.emu") }
                val running = assertIs<Running>(readRequest())
                assertEquals(listOf("org.emu"), running.look)
                assertFalse(running.end)
                reply(RunningPackages(running.id, listOf("org.emu")))
                assertTrue(seen.await())
            }
        }

    @Test
    fun beforeAWriteWhatIsLeftEnds() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val seen = async(Dispatchers.IO) { session.seesBeforeWrite(setOf("org.emu")) }
                val running = assertIs<Running>(readRequest())
                assertTrue(running.end)
                reply(RunningPackages(running.id, emptyList()))
                assertFalse(seen.await())
            }
        }

    @Test
    fun aHeldProcessIsNamedSoThatOnlyTheOthersCount() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val seen = async(Dispatchers.IO) { session.seesBesides(41, setOf("org.emu")) }
                val running = assertIs<Running>(readRequest())
                assertEquals(41, running.besides)
                assertTrue(running.end)
                reply(RunningPackages(running.id, listOf("org.emu")))
                assertTrue(seen.await())
            }
        }

    @Test
    fun anUnexpectedAnswerCountsThePackageAsRunning() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val seen = async(Dispatchers.IO) { session.sees("org.emu") }
                reply(Ok(readRequest().id))
                assertTrue(seen.await())
            }
        }

    @Test
    fun aPackageTheHelperDoesntListIsNotRunning() =
        runBlocking {
            withTimeout(TIMEOUT) {
                val seen = async(Dispatchers.IO) { session.sees("org.emu") }
                reply(RunningPackages(readRequest().id, listOf("org.other")))
                assertFalse(seen.await())
            }
        }
}

/** Much longer than a session waits for a write, so only hanging up can end one before it. */
private const val STUCK_MS = 30_000L

/** A socket the helper has stopped reading: a write blocks until it's closed, or for [STUCK_MS]. */
private class StuckOutput : OutputStream() {
    private val closed = CountDownLatch(1)

    /** Whether the session closing this ended the write. */
    @Volatile
    var hungUp = false
        private set

    override fun write(b: Int) = block()

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) = block()

    override fun close() = closed.countDown()

    private fun block() {
        hungUp = closed.await(STUCK_MS, TimeUnit.MILLISECONDS)
        throw IOException("nobody reads")
    }
}
