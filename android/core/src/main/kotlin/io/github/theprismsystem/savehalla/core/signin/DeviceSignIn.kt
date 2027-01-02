package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.romm.TokenPoll

/** The two calls of RomM's device sign-in, which [RommClient] makes. */
interface DeviceAuth {
    suspend fun startDeviceSignIn(
        identifier: String,
        name: String,
        clientVersion: String,
        scopes: List<String>,
    ): DeviceCode

    suspend fun pollDeviceToken(deviceCode: String): TokenPoll
}

sealed interface SignInResult {
    /** [scopes] are what the player approved, and [endsAtMs] when they let the sign-in end, if ever. */
    data class SignedIn(
        val token: String,
        val deviceId: String,
        val scopes: Set<String>,
        val endsAtMs: Long? = null,
    ) : SignInResult

    /** The player approved it without the [permissions], which a sync can't do without. */
    data class Lacks(
        val permissions: List<String>,
    ) : SignInResult

    data object Denied : SignInResult

    data object Expired : SignInResult
}

/**
 * Signs this device in. Asks RomM for a code, shows it once through `onCode`, then polls until the
 * code expires. The interval is the one RomM sets, 5 seconds slower after each "slow down".
 */
class DeviceSignIn(
    private val client: DeviceAuth,
    private val sleep: suspend (Long) -> Unit,
    private val now: () -> Long,
) {
    suspend fun run(
        identifier: String,
        deviceName: String,
        appVersion: String,
        scopes: List<String>,
        onCode: (DeviceCode) -> Unit,
    ): SignInResult {
        val code = client.startDeviceSignIn(identifier, deviceName, appVersion, scopes)
        onCode(code)
        val deadline = now() + code.expiresIn * MS
        var interval = code.interval * MS
        var result: SignInResult? = null
        while (result == null && now() + interval < deadline) {
            sleep(interval)
            when (val poll = poll(code.deviceCode)) {
                TokenPoll.Pending -> Unit
                TokenPoll.SlowDown -> interval += SLOW_DOWN_MS
                TokenPoll.Denied -> result = SignInResult.Denied
                TokenPoll.Expired -> result = SignInResult.Expired
                is TokenPoll.Granted -> result = signedIn(poll)
            }
        }
        if (result == null) sleep(deadline - now())
        return result ?: SignInResult.Expired
    }

    /** A token that can't sync would be refused at the first upload, and the player asked to sign in once more. */
    private fun signedIn(granted: TokenPoll.Granted): SignInResult {
        val lacking = SignInScopes.lacking(granted.scopes)
        return if (lacking.isEmpty()) {
            val endsAtMs = granted.expiresAt?.let(RommTime::epochMs)
            SignInResult.SignedIn(granted.token, granted.deviceId, granted.scopes, endsAtMs)
        } else {
            SignInResult.Lacks(lacking)
        }
    }

    /** A poll that couldn't reach RomM, or that RomM failed, counts as still waiting: the player may have approved. */
    private suspend fun poll(deviceCode: String): TokenPoll =
        try {
            client.pollDeviceToken(deviceCode)
        } catch (e: RommException) {
            when {
                (e as? RommException.Http)?.code == RommException.TOO_MANY -> TokenPoll.SlowDown
                e.retryable -> TokenPoll.Pending
                else -> throw e
            }
        }

    private companion object {
        const val MS = 1_000L
        const val SLOW_DOWN_MS = 5_000L
    }
}
