package io.github.theprismsystem.savehalla.core.helper

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** The helper couldn't answer, which says nothing about the file or game it was asked for. */
sealed class HelperUnavailable(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** The helper didn't answer a call within [timeoutMs]. */
class HelperTimeout(
    timeoutMs: Long,
) : HelperUnavailable("The root helper didn't answer within $timeoutMs ms")

class HelperGone(
    cause: Throwable? = null,
) : HelperUnavailable(MESSAGE, cause) {
    companion object {
        const val MESSAGE = "The root helper isn't answering"
    }
}

/**
 * The app's side of a connection to the helper: requests and their answers, and the helper's events.
 * [onClose] shuts the connection down, which on Android is what wakes a read blocked on a local socket.
 */
class HelperSession(
    private val input: InputStream,
    private val output: OutputStream,
    private val scope: CoroutineScope,
    private val onClose: () -> Unit = {},
) {
    private val ids = AtomicLong(0)
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<Pair<HelperResponse, ByteArray>>>()
    private val writing = Mutex()

    // A listener too slow to keep up loses the oldest events, never the newest. A death that
    // arrives last is the one that says an emulator has closed.
    private val eventFlow =
        MutableSharedFlow<HelperEvent>(
            extraBufferCapacity = EVENT_BUFFER,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    @Volatile
    private var closed = false

    val events: SharedFlow<HelperEvent> = eventFlow

    private val reader = scope.launch(Dispatchers.IO) { readAll() }

    /**
     * Sends the request [build] makes with a fresh id, with [payload] after it, and waits for its
     * answer. Throws [HelperGone], or [HelperTimeout] after [timeoutMs].
     */
    suspend fun call(
        payload: ByteArray = ByteArray(0),
        timeoutMs: Long = CALL_TIMEOUT_MS,
        build: (Long) -> HelperRequest,
    ): Pair<HelperResponse, ByteArray> {
        val id = ids.incrementAndGet()
        // Made before the call is noted, so a request that can't be built leaves nothing waiting.
        val header = HelperJson.json.encodeToString(HelperRequest.serializer(), build(id)).encodeToByteArray()
        return withTimeoutOrNull(timeoutMs) { send(id, header, payload, timeoutMs).await() } ?: run {
            pending.remove(id)
            throw HelperTimeout(timeoutMs)
        }
    }

    /** Notes the call [id] as waiting and sends it, or throws [HelperGone]. */
    private suspend fun send(
        id: Long,
        header: ByteArray,
        payload: ByteArray,
        timeoutMs: Long,
    ): CompletableDeferred<Pair<HelperResponse, ByteArray>> {
        val answer = CompletableDeferred<Pair<HelperResponse, ByteArray>>()
        pending[id] = answer
        if (closed) {
            pending.remove(id)
            throw HelperGone()
        }
        try {
            writing.withLock { write(header, payload, timeoutMs) }
        } catch (e: IOException) {
            pending.remove(id)
            throw HelperGone(e)
        }
        return answer
    }

    /**
     * Writes one frame. A helper that has stopped reading would block the write, and every call
     * waiting behind it, for good. A blocked write can't be cancelled. So after [timeoutMs] the
     * session hangs up, which ends the write.
     */
    private suspend fun write(
        header: ByteArray,
        payload: ByteArray,
        timeoutMs: Long,
    ) {
        val hangUp =
            scope.launch {
                delay(timeoutMs)
                close()
            }
        try {
            withContext(Dispatchers.IO) { FrameCodec.write(output, header, payload) }
        } finally {
            hangUp.cancel()
        }
    }

    /** True once the helper has hung up or [close] was called. */
    val isGone: Boolean get() = !reader.isActive

    /** Returns once the helper has hung up or [close] was called. */
    suspend fun awaitGone() {
        reader.join()
    }

    fun close() {
        shutDown()
        reader.cancel()
        runCatching { onClose() }
        runCatching { input.close() }
        runCatching { output.close() }
    }

    private fun readAll() {
        try {
            while (true) {
                val frame = FrameCodec.read(input) ?: break
                val header = frame.header.decodeToString()
                val response = HelperJson.json.decodeFromString(HelperResponse.serializer(), header)
                if (response is EventPush) {
                    eventFlow.tryEmit(response.event)
                } else {
                    pending.remove(response.id)?.complete(response to frame.payload)
                }
            }
        } catch (_: IOException) {
            // The connection ended. Every waiting call fails below.
        } catch (_: SerializationException) {
            // A helper that speaks something else is treated as gone.
        } finally {
            shutDown()
        }
    }

    private fun shutDown() {
        closed = true
        // Over the live map: calls end while this runs, and a copy of a map that empties meanwhile can't be made.
        pending.keys.forEach { id -> pending.remove(id)?.completeExceptionally(HelperGone()) }
    }

    companion object {
        private const val EVENT_BUFFER = 256

        /** How long a call waits for its answer. */
        const val CALL_TIMEOUT_MS = 30_000L

        /** How long a walk of a whole save folder waits. */
        const val WALK_TIMEOUT_MS = 120_000L
    }
}
