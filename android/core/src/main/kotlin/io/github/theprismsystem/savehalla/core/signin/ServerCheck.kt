package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.SemVer
import io.github.theprismsystem.savehalla.core.romm.Heartbeat
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommException
import okhttp3.HttpUrl

sealed interface ServerCheckResult {
    /** RomM is at [address], which can be another than the one typed. */
    data class Ok(
        val address: HttpUrl,
    ) : ServerCheckResult

    data object Unreachable : ServerCheckResult

    /** Something answered over https, but Android doesn't trust its certificate. */
    data object Untrusted : ServerCheckResult

    /** Something answered, but not as RomM does. */
    data object NotRomm : ServerCheckResult

    /** The typed address leads to another host, [address]. The player must type that one to sign in there. */
    data class Elsewhere(
        val address: String,
    ) : ServerCheckResult

    data class TooOld(
        val version: String,
    ) : ServerCheckResult

    /** RomM answered the sign-in, but turned it down. [reason] is what it said. */
    data class Refused(
        val reason: String,
    ) : ServerCheckResult

    /** The player approved the sign-in without these [permissions]. */
    data class Lacks(
        val permissions: List<String>,
    ) : ServerCheckResult

    /** RomM allowed the sign-in, but this device couldn't keep it. */
    data object NotKept : ServerCheckResult
}

/** Whether the address the player typed is a RomM SaveHalla can use. */
object ServerCheck {
    val MINIMUM = SemVer(5, 5, 0)

    /** What to say when device sign-in failed with [e]: only a RomM that didn't answer is unreachable. */
    fun signInFailure(e: RommException): ServerCheckResult =
        if (e is RommException.Unreachable) unreachable(e) else ServerCheckResult.Refused(e.message.orEmpty())

    /**
     * Looks for RomM at [server] with [heartbeat]. When something else answers there, as at the address of one of
     * RomM's pages, looks at the addresses above it.
     */
    suspend fun find(
        server: HttpUrl,
        heartbeat: suspend (HttpUrl) -> Heartbeat,
    ): ServerCheckResult {
        val typed = check(server, heartbeat)
        var found: ServerCheckResult? = typed.takeIf { it != ServerCheckResult.NotRomm }
        val above = ServerAddress.above(server).iterator()
        while (found == null && above.hasNext()) {
            val result = check(above.next(), heartbeat)
            if (result is ServerCheckResult.Ok || result is ServerCheckResult.TooOld) found = result
        }
        return found ?: typed
    }

    private suspend fun check(
        server: HttpUrl,
        heartbeat: suspend (HttpUrl) -> Heartbeat,
    ): ServerCheckResult =
        try {
            check(heartbeat(server))
        } catch (e: RommException.Unreachable) {
            unreachable(e)
        } catch (e: RommException.Moved) {
            elsewhere(server, e.to)
        } catch (_: RommException) {
            ServerCheckResult.NotRomm
        }

    private fun unreachable(e: RommException.Unreachable) =
        if (e.isUntrusted) ServerCheckResult.Untrusted else ServerCheckResult.Unreachable

    /** Only for RomM on another host. A sign-in page in front of it isn't where RomM is, and http is no step up. */
    private fun elsewhere(
        server: HttpUrl,
        to: HttpUrl?,
    ): ServerCheckResult {
        val base = to?.toString()?.substringBefore('?')
        val isRomm = base?.endsWith("/${RommClient.HEARTBEAT}") == true && (to.isHttps || !server.isHttps)
        return if (base != null && isRomm) {
            ServerCheckResult.Elsewhere(base.removeSuffix(RommClient.HEARTBEAT))
        } else {
            ServerCheckResult.NotRomm
        }
    }

    private fun check(heartbeat: Heartbeat): ServerCheckResult {
        val version = heartbeat.version
        val parsed = SemVer.parse(version)
        return when {
            version.isBlank() -> ServerCheckResult.NotRomm
            // A build that reports no version number, such as one from source, gets the benefit of the doubt.
            parsed == null -> ServerCheckResult.Ok(heartbeat.address)
            parsed < MINIMUM -> ServerCheckResult.TooOld(version)
            else -> ServerCheckResult.Ok(heartbeat.address)
        }
    }
}
