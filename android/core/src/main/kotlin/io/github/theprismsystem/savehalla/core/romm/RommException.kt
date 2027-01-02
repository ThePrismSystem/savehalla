package io.github.theprismsystem.savehalla.core.romm

import okhttp3.HttpUrl
import java.io.IOException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLPeerUnverifiedException

/** What went wrong talking to RomM. Messages never hold the server's address or the token. */
sealed class RommException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** RomM refused this device's token: a 401, or a 403 in RomM's own words. */
    class Unauthorized : RommException("RomM didn't accept this device's sign-in")

    /** Another device saved to the slot since this device last synced (409). */
    class Conflict(
        val detail: String?,
    ) : RommException("RomM has a newer save in this slot")

    class Http(
        val code: Int,
        val detail: String?,
    ) : RommException("RomM answered $code" + (detail?.let { ": $it" } ?: ""))

    class Unreachable(
        cause: IOException,
    ) : RommException("RomM can't be reached (${cause::class.simpleName})", cause)

    /** Something between this device and RomM, such as a firewall, refused the request (403). */
    class Blocked : RommException("Something in front of RomM refused the request (403)")

    /**
     * The address sends requests on to [to], where neither the token nor a save goes. Null when the answer
     * doesn't say where.
     */
    class Moved(
        val to: HttpUrl?,
    ) : RommException(
            "RomM's address sends SaveHalla to another one. Sign in again, so that SaveHalla can use that one",
        )

    /** The stored sign-in couldn't be read on this device for now, so nothing was sent. */
    class TokenUnreadable(
        cause: IOException,
    ) : RommException("SaveHalla couldn't read its stored sign-in: ${cause.message}", cause)

    /** RomM answered with success, but with a body SaveHalla couldn't read, so what it did is unknown. */
    val unreadableAnswer: Boolean get() = this is Http && code in OK_CODES

    /**
     * Worth trying again later: RomM couldn't be reached, failed itself or has too many requests, or the sign-in
     * couldn't be read yet. Any other answer will be the same.
     */
    val retryable: Boolean
        get() =
            this is Unreachable ||
                this is TokenUnreadable ||
                (this is Http && (code >= SERVER_ERROR || code in BUSY))

    /** Android doesn't trust the certificate of the server, so nothing was sent to it. */
    val isUntrusted: Boolean
        get() =
            cause?.let(::causes).orEmpty().any {
                it is CertificateException || it is CertPathValidatorException || it is SSLPeerUnverifiedException
            }

    internal companion object {
        const val TOO_MANY = 429
        private const val SERVER_ERROR = 500

        /**
         * This failure and all below it. If a server has more than one address, OkHttp throws the first failure,
         * and the others are suppressed in it.
         */
        private fun causes(e: Throwable): Sequence<Throwable> =
            generateSequence(e) { it.cause }.flatMap { sequenceOf(it) + it.suppressed.asSequence().flatMap(::causes) }

        private val OK_CODES = 200..299

        /** Request Timeout, Too Early and Too Many Requests. */
        private val BUSY = setOf(408, 425, TOO_MANY)
    }
}
