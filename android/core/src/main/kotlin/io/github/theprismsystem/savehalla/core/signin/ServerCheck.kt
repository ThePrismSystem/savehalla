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
}

/** Whether the address the player typed is a RomM SaveHalla can use. */
object ServerCheck {
    val MINIMUM = SemVer(5, 5, 0)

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
