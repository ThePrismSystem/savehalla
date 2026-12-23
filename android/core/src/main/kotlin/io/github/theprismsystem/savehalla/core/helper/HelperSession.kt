package io.github.theprismsystem.savehalla.core.helper

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class HelperGone(
    cause: Throwable? = null,
) : IOException(MESSAGE, cause) {
    companion object {
        const val MESSAGE = "The helper isn't answering"
    }
}

/**
 * The app's side of a connection to the helper: requests and their answers, and the helper's events.
 * [onClose] shuts the connection down, which on Android is what wakes a read blocked on a local socket.
 */
class HelperSession(
    private val input: InputStream,
    private val output: OutputStream,
    scope: CoroutineScope,
    private val onClose: () -> Unit = {},
) {
    private val ids = AtomicLong(0)
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<Pair<HelperResponse, ByteArray>>>()
    private val writing = Mutex()
    private val eventFlow = MutableSharedFlow<HelperEvent>(extraBufferCapacity = EVENT_BUFFER)

    @Volatile
    private var closed = false

    val events: SharedFlow<HelperEvent> = eventFlow

    private val reader = scope.launch(Dispatchers.IO) { readAll() }

    /**
     * Sends the request [build] makes with a fresh id, with [payload] after it, and waits for its
     * answer, or throws [HelperGone].
     */
    suspend fun call(
        payload: ByteArray = ByteArray(0),
        build: (Long) -> HelperRequest,
    ): Pair<HelperResponse, ByteArray> {
        val id = ids.incrementAndGet()
        val answer = CompletableDeferred<Pair<HelperResponse, ByteArray>>()
        pending[id] = answer
        if (closed) {
            pending.remove(id)
            throw HelperGone()
        }
        val header = HelperJson.json.encodeToString(HelperRequest.serializer(), build(id)).encodeToByteArray()
        try {
            writing.withLock { withContext(Dispatchers.IO) { FrameCodec.write(output, header, payload) } }
        } catch (e: IOException) {
            pending.remove(id)
            throw HelperGone(e)
        }
        return answer.await()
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
            // The connection ended; every waiting call fails below.
        } catch (_: SerializationException) {
            // A helper that speaks something else is treated as gone.
        } finally {
            shutDown()
        }
    }

    private fun shutDown() {
        closed = true
        pending.keys.toList().forEach { id -> pending.remove(id)?.completeExceptionally(HelperGone()) }
    }

    private companion object {
        const val EVENT_BUFFER = 64
    }
}
