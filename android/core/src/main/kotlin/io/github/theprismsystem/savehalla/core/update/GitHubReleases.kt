package io.github.theprismsystem.savehalla.core.update

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Why GitHub's releases or a file of one couldn't be read. */
sealed class UpdateException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause) {
    class Unreachable(
        cause: IOException,
    ) : UpdateException("GitHub can't be reached", cause)

    /** GitHub takes no more requests from this network for now. */
    class Busy : UpdateException("GitHub takes no more requests for now")

    class Unusable(
        message: String,
    ) : UpdateException(message)

    /** The device couldn't write the file, as without free space. */
    class NotWritten(
        cause: IOException,
    ) : UpdateException("The download couldn't be written", cause)
}

/**
 * SaveHalla's releases on GitHub. Everything goes over HTTPS, also after a redirect, and nothing tells of the
 * player.
 */
class GitHubReleases(
    http: OkHttpClient,
    private val api: HttpUrl = API.toHttpUrl(),
) {
    // Without this, a redirect could lead from HTTPS to plain HTTP, which the app allows for RomM.
    private val http = http.newBuilder().followSslRedirects(false).build()

    /** The releases that have their APK, in GitHub's order. */
    suspend fun list(): List<Release> {
        val url = api.newBuilder().addQueryParameter("per_page", "$PAGE").build()
        val body =
            call(url) {
                val source = it.body.source()
                if (source.request(LIST_BYTES)) throw UpdateException.Unusable("GitHub sent a list that is too large")
                source.readUtf8()
            }
        return try {
            JSON.decodeFromString(ListSerializer(ReleaseDto.serializer()), body).mapNotNull(::releaseOf)
        } catch (_: IllegalArgumentException) {
            // Also a SerializationException, which extends it.
            throw UpdateException.Unusable("GitHub sent a list SaveHalla can't read")
        }
    }

    /** The SHA-256 the release names for its APK. */
    suspend fun sha256(release: Release): String {
        val text =
            call(release.sha256Url.toUrl()) {
                it.body.source().run {
                    request(HASH_FILE)
                    buffer.readUtf8()
                }
            }
        return text
            .trim()
            .substringBefore(' ')
            .lowercase()
            .takeIf(HASH::matches)
            ?: throw UpdateException.Unusable("The release's checksum can't be read")
    }

    /** Downloads the release's APK to [into], telling [onBytes] how much is there. A failed one leaves no file. */
    suspend fun download(
        release: Release,
        into: File,
        onBytes: (Long) -> Unit = {},
    ) {
        try {
            call(release.apkUrl.toUrl()) { copy(it.body.byteStream(), into, release.size, onBytes) }
        } catch (e: IOException) {
            into.delete()
            throw e
        }
    }

    private fun copy(
        from: InputStream,
        into: File,
        size: Long,
        onBytes: (Long) -> Unit,
    ) {
        local { into.outputStream() }.use { out ->
            val buffer = ByteArray(BUFFER)
            var done = 0L
            var read = from.read(buffer)
            while (read >= 0) {
                done += read
                if (done > size) throw UpdateException.Unusable("The download is larger than the release says")
                local { out.write(buffer, 0, read) }
                onBytes(done)
                read = from.read(buffer)
            }
        }
    }

    private fun <T> local(write: () -> T): T =
        try {
            write()
        } catch (e: IOException) {
            throw UpdateException.NotWritten(e)
        }

    private fun String.toUrl(): HttpUrl =
        toHttpUrlOrNull() ?: throw UpdateException.Unusable("The release names a file SaveHalla can't download")

    private suspend fun <T> call(
        url: HttpUrl,
        read: (Response) -> T,
    ): T {
        if (!url.isHttps) throw UpdateException.Unusable("The release names an address without HTTPS")
        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(Request.Builder().url(url).build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) = continuation.resumeWithException(UpdateException.Unreachable(e))

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        // Thrown here, it would end OkHttp's thread and leave the caller waiting.
                        try {
                            continuation.resume(response.use { read(checked(it)) })
                        } catch (e: UpdateException) {
                            continuation.resumeWithException(e)
                        } catch (e: IOException) {
                            continuation.resumeWithException(UpdateException.Unreachable(e))
                        }
                    }
                },
            )
        }
    }

    private fun checked(response: Response): Response =
        when {
            response.isSuccessful -> response
            response.code in BUSY -> throw UpdateException.Busy()
            else -> throw UpdateException.Unusable("GitHub answered ${response.code}")
        }

    @Serializable
    private data class ReleaseDto(
        @SerialName("tag_name") val tag: String,
        val draft: Boolean = false,
        @SerialName("published_at") val publishedAt: String? = null,
        val body: String? = null,
        val assets: List<AssetDto> = emptyList(),
    )

    @Serializable
    private data class AssetDto(
        val name: String,
        val size: Long = 0,
        @SerialName("browser_download_url") val url: String,
    )

    companion object {
        const val API = "https://api.github.com/repos/ThePrismSystem/savehalla/releases"
        private const val PAGE = 100
        private const val BUFFER = 64 * 1024
        private const val HASH_FILE = 1024L
        private const val LIST_BYTES = 8L * 1024 * 1024
        private const val FORBIDDEN = 403
        private const val TOO_MANY = 429

        /** GitHub answers these once a network used up its requests. */
        private val BUSY = setOf(FORBIDDEN, TOO_MANY)
        private val HASH = Regex("[0-9a-f]{64}")
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Null for a draft, another tag, or a release whose files aren't there yet. */
        private fun releaseOf(dto: ReleaseDto): Release? {
            val version = AppVersion.ofTag(dto.tag).takeUnless { dto.draft } ?: return null
            val name = "savehalla-${version.name}.apk"
            val apk = dto.assets.firstOrNull { it.name == name }
            val hash = dto.assets.firstOrNull { it.name == "$name.sha256" }
            return if (apk == null || hash == null) {
                null
            } else {
                Release(
                    version.name,
                    version.code,
                    dto.publishedAt.orEmpty(),
                    dto.body.orEmpty(),
                    apk.url,
                    hash.url,
                    apk.size,
                )
            }
        }
    }
}
