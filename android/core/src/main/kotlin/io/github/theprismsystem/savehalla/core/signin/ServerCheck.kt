package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.SemVer
import io.github.theprismsystem.savehalla.core.romm.Heartbeat
import io.github.theprismsystem.savehalla.core.romm.RommException

sealed interface ServerCheckResult {
    data object Ok : ServerCheckResult

    data object Unreachable : ServerCheckResult

    /** Something answered, but not as RomM does. */
    data object NotRomm : ServerCheckResult

    data class TooOld(
        val version: String,
    ) : ServerCheckResult

    /** RomM answered the sign-in, but turned it down; [reason] is what it said. */
    data class Refused(
        val reason: String,
    ) : ServerCheckResult
}

/** Whether the address the player typed is a RomM SaveHalla can use. */
object ServerCheck {
    val MINIMUM = SemVer(5, 5, 0)

    /** What to say when device sign-in failed with [e]: only a RomM that didn't answer is unreachable. */
    fun signInFailure(e: RommException): ServerCheckResult =
        if (e is RommException.Unreachable) {
            ServerCheckResult.Unreachable
        } else {
            ServerCheckResult.Refused(
                e.message.orEmpty(),
            )
        }

    fun check(heartbeat: Result<Heartbeat>): ServerCheckResult {
        val error = heartbeat.exceptionOrNull()
        if (error != null) {
            return if (error is RommException.Unreachable) ServerCheckResult.Unreachable else ServerCheckResult.NotRomm
        }
        val version = heartbeat.getOrThrow().version
        val parsed = SemVer.parse(version)
        return when {
            version.isBlank() -> ServerCheckResult.NotRomm
            // A build that reports no version number, such as one from source, gets the benefit of the doubt.
            parsed == null -> ServerCheckResult.Ok
            parsed < MINIMUM -> ServerCheckResult.TooOld(version)
            else -> ServerCheckResult.Ok
        }
    }
}
