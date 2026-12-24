package io.github.theprismsystem.savehalla.core.romm

import java.io.IOException

/** What went wrong talking to RomM. Messages never hold the server's address or the token. */
sealed class RommException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** RomM refused this device's token (401 or 403). */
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

    /** The stored sign-in couldn't be read on this device for now, so nothing was sent. */
    class TokenUnreadable(
        cause: IOException,
    ) : RommException("SaveHalla couldn't read its stored sign-in: ${cause.message}", cause)

    /** RomM answered with success, but with a body SaveHalla couldn't read, so what it did is unknown. */
    val unreadableAnswer: Boolean get() = this is Http && code in OK_CODES

    /**
     * Worth trying again later: RomM couldn't be reached or failed itself, or the sign-in couldn't be read
     * yet. Any other answer will be the same.
     */
    val retryable: Boolean
        get() = this is Unreachable || this is TokenUnreadable || (this is Http && code >= SERVER_ERROR)

    private companion object {
        const val SERVER_ERROR = 500
        val OK_CODES = 200..299
    }
}
