package io.github.theprismsystem.savehalla.core.net

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException

/**
 * Sends [request] and gives what [read] makes of the answer. A failure to send it or to read the answer throws what
 * [failed] makes of it. Any other exception of [read] comes through as it is. Cancelling ends the request.
 */
internal suspend fun <T> OkHttpClient.await(
    request: Request,
    failed: (IOException) -> Exception,
    read: (Response) -> T,
): T =
    suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(
                    call: Call,
                    e: IOException,
                ) = continuation.resumeWithException(failed(e))

                // Thrown here, an exception would end OkHttp's thread and leave the caller waiting.
                override fun onResponse(
                    call: Call,
                    response: Response,
                ) = continuation.resumeWith(
                    runCatching { response.use(read) }
                        .recoverCatching { throw if (it is IOException) failed(it) else it },
                )
            },
        )
    }
