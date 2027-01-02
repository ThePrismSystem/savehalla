package io.github.theprismsystem.savehalla.core.romm

import io.github.theprismsystem.savehalla.core.net.await
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/** Stops a request that a redirect takes to another server than [baseUrl]'s, before anything is sent there. */
internal class SameServer(
    private val baseUrl: HttpUrl,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val to = chain.request().url
        val isHere = to.scheme == baseUrl.scheme && to.host == baseUrl.host && to.port == baseUrl.port
        if (!isHere) throw LeadsAway(RommException.Moved(to))
        return chain.proceed(chain.request())
    }

    /** What ends a request in OkHttp's own code, which lets only an [IOException] through. */
    class LeadsAway(
        val moved: RommException.Moved,
    ) : IOException(moved.message)
}

/** Finds the address RomM answers at, for before the sign-in. It sends no token. */
internal class ServerSearch(
    private val baseUrl: HttpUrl,
    client: OkHttpClient,
) {
    private val http = client.newBuilder().followRedirects(false).build()

    /**
     * Asks for [path] and follows redirects on the same host, but not from https to http. Gives the answer with the
     * base address it came from. Throws [RommException.Moved] for a redirect to anywhere else.
     */
    suspend fun find(path: String): Pair<HttpUrl, RommHttp.Answer> {
        var at = baseUrl.newBuilder().addPathSegments(path).build()
        repeat(MAX_REDIRECTS) {
            val (answer, next) =
                http.await(Request.Builder().url(at).build(), RommException::Unreachable) { response ->
                    val to = response.header("Location").takeIf { response.code in RommHttp.REDIRECTS }
                    RommHttp.answer(response) to to?.let(response.request.url::resolve)
                }
            if (next == null) return at.withoutEnd(path) to answer
            if (next.host != at.host || (at.isHttps && !next.isHttps)) throw RommException.Moved(next)
            at = next
        }
        throw RommException.Moved(at)
    }

    /** This address without the [path] at its end. A redirect to some other page leaves [baseUrl]. */
    private fun HttpUrl.withoutEnd(path: String): HttpUrl {
        val end = "/$path"
        if (!encodedPath.endsWith(end)) return baseUrl
        return newBuilder().encodedPath("${encodedPath.removeSuffix(end)}/").query(null).build()
    }

    private companion object {
        const val MAX_REDIRECTS = 5
    }
}
