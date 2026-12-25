package io.github.theprismsystem.savehalla.core.romm

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Requests to RomM with the device's token, and its answers turned into values or [RommException]s. */
internal class RommHttp(
    private val baseUrl: HttpUrl,
    private val token: () -> String?,
    private val http: OkHttpClient,
) {
    /** For requests RomM may work on for minutes before it answers, such as joining the parts of a large game. */
    private val patient = http.newBuilder().readTimeout(PATIENCE).build()

    class Answer(
        val code: Int,
        val body: String,
    )

    fun url(path: String): HttpUrl.Builder = baseUrl.newBuilder().addPathSegments(path)

    suspend fun <T> get(
        url: HttpUrl,
        serializer: KSerializer<T>,
        slow: Boolean = false,
    ): T = decode(check(send(url, slow) { get() }), serializer)

    suspend fun <T> post(
        url: HttpUrl,
        body: RequestBody,
        serializer: KSerializer<T>,
        slow: Boolean = false,
    ): T = decode(check(send(url, slow) { post(body) }), serializer)

    /**
     * Sends the request [build] makes, with the token, and gives the answer whatever its status. RomM gets
     * minutes to answer a [slow] one.
     */
    suspend fun send(
        url: HttpUrl,
        slow: Boolean = false,
        build: Request.Builder.() -> Unit,
    ): Answer = call(request(url).apply(build).build(), if (slow) patient else http, ::answer)

    /**
     * Writes a successful answer's body to [into]; any other answer throws as [check] does and leaves
     * no file. A failure to write [into] throws [DownloadNotWritten], not [RommException.Unreachable].
     */
    suspend fun download(
        url: HttpUrl,
        into: File,
    ) {
        val failed =
            call(request(url).get().build(), patient) { response ->
                // RomM sends a save or state as a file; a web page comes from something in front of it, such
                // as a sign-in page, and would be written over the player's save.
                if (response.code in OK_CODES && response.body.contentType()?.subtype == "html") {
                    throw RommException.Http(response.code, "a web page in place of the file")
                } else if (response.code in OK_CODES) {
                    copy(response.body.byteStream(), into)
                    null
                } else {
                    Answer(response.code, response.body.string())
                }
            }
        failed?.let(::check)
    }

    fun check(answer: Answer): String =
        when {
            answer.code in OK_CODES -> answer.body
            answer.code == UNAUTHORIZED || answer.code == FORBIDDEN -> throw RommException.Unauthorized()
            answer.code == CONFLICT -> throw RommException.Conflict(detailOf(answer.body))
            else -> throw RommException.Http(answer.code, detailOf(answer.body))
        }

    fun <T> decode(
        body: String,
        serializer: KSerializer<T>,
    ): T =
        try {
            JSON.decodeFromString(serializer, body)
        } catch (e: IllegalArgumentException) {
            // Also a SerializationException, which extends it.
            throw RommException.Http(OK, "RomM sent an answer SaveHalla can't read (${e::class.simpleName})")
        }

    /** RomM's `detail`: a string as it is, anything else (a validation list) as JSON text. */
    fun detailOf(body: String): String? {
        val detail =
            try {
                JSON.decodeFromString(ErrorDto.serializer(), body).detail
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        return when (detail) {
            null -> null
            is JsonPrimitive -> detail.content
            else -> detail.toString()
        }
    }

    private fun request(url: HttpUrl): Request.Builder {
        val builder = Request.Builder().url(url)
        val token =
            try {
                token()
            } catch (e: IOException) {
                throw RommException.TokenUnreadable(e)
            }
        token?.let { builder.header("Authorization", "Bearer $it") }
        return builder
    }

    private suspend fun <T> call(
        request: Request,
        client: OkHttpClient,
        read: (Response) -> T,
    ): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        continuation.resumeWithException(RommException.Unreachable(e))
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        try {
                            continuation.resume(response.use(read))
                        } catch (e: RommException) {
                            // Thrown here, it would end OkHttp's thread and leave the caller waiting.
                            continuation.resumeWithException(e)
                        } catch (e: DownloadNotWritten) {
                            continuation.resumeWithException(e)
                        } catch (e: IOException) {
                            continuation.resumeWithException(RommException.Unreachable(e))
                        }
                    }
                },
            )
        }

    companion object {
        private fun answer(response: Response) = Answer(response.code, response.body.string())

        /** Copies [from] into [into]; reading is RomM's side, a failed write the device's. */
        private fun copy(
            from: InputStream,
            into: File,
        ) {
            val out = local(into) { into.outputStream() }
            out.use {
                val buffer = ByteArray(BUFFER)
                var read = from.read(buffer)
                while (read >= 0) {
                    local(into) { out.write(buffer, 0, read) }
                    read = from.read(buffer)
                }
            }
        }

        private fun <T> local(
            into: File,
            write: () -> T,
        ): T =
            try {
                write()
            } catch (e: IOException) {
                throw DownloadNotWritten(into, e)
            }

        private const val BUFFER = 64 * 1024
        private val PATIENCE = Duration.ofMinutes(10)

        val JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
        const val BAD_REQUEST = 400
        private const val OK = 200
        private val OK_CODES = 200..299
        private const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val CONFLICT = 409
    }
}

/** A download RomM sent that couldn't be written to this device, as on a full card. */
class DownloadNotWritten(
    into: File,
    cause: IOException,
) : IOException("Couldn't write ${into.name} on this device: ${cause.message}", cause)

internal val JSON_TYPE = "application/json".toMediaType()
internal val BINARY_TYPE = "application/octet-stream".toMediaType()

/** [value] as a JSON request body. */
internal fun <T> jsonBody(
    serializer: KSerializer<T>,
    value: T,
): RequestBody = RommHttp.JSON.encodeToString(serializer, value).toRequestBody(JSON_TYPE)

/** RomM's systems; both clients read them the same way. */
internal suspend fun RommHttp.platforms(): List<RommPlatform> =
    get(url("api/platforms").build(), ListSerializer(PlatformDto.serializer())).map {
        RommPlatform(it.id, it.slug, it.name)
    }
