package io.github.theprismsystem.savehalla.account

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.isAnotherLibrary
import io.github.theprismsystem.savehalla.core.signin.SignInResult
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * The signed-in RomM account: the token in [vault], the server and device in [settings].
 *
 * Signing in to another server or account than before hands the change to [onNewServer]. That forgets the old
 * server's games, and makes the change once nothing works for that server any more. Signing out
 * calls [onSignOut], to stop work that would go on calling RomM.
 *
 * [onRefused] hears once that RomM refused the token. [onSignedIn] hears of the settings after each
 * sign-in, so closes skipped while signed out can be backed up.
 */
class AccountRepository(
    private val settings: JsonFileStore<Settings>,
    private val vault: TokenStore,
    private val onSignOut: () -> Unit = {},
    private val onSignedIn: (Settings) -> Unit = {},
    private val onRefused: () -> Unit = {},
    private val onNewServer: (change: () -> Unit) -> Unit = { it() },
) {
    fun token(): String? = vault.load()

    /** The token while [server] is the one signed in to: a client outliving a change of server gets none. */
    @Synchronized
    fun tokenFor(server: String): String? = if (settings.read().serverUrl == server) vault.load() else null

    fun signIn(
        result: SignInResult.SignedIn,
        server: String,
        deviceName: String,
    ) {
        // First, as a sign-in this device can't keep must not cost what is known of the old server. The token stays
        // out of use until then, or a request under way would send it to that server.
        val keepToken = vault.seal(result.token)
        val change = { store(result, server, deviceName, keepToken) }
        if (settings.read().isAnotherLibrary(server, result.deviceId)) onNewServer(change) else change()
        onSignedIn(settings.read())
    }

    @Synchronized
    private fun store(
        result: SignInResult.SignedIn,
        server: String,
        deviceName: String,
        keepToken: () -> Unit,
    ) {
        keepToken()
        settings.update {
            it.copy(
                serverUrl = server,
                deviceName = deviceName,
                deviceId = result.deviceId,
                lastDeviceId = result.deviceId,
                signedOut = false,
                scopes = result.scopes,
                signInEndsAtMs = result.endsAtMs,
                uploadGames = it.uploadGames && SignInScopes.allowUploads(result.scopes),
            )
        }
    }

    /** RomM refused the token. Uploads stop until the player signs in again. */
    fun markSignedOut() {
        val before = settings.read().signedOut
        settings.update { it.copy(signedOut = true) }
        if (!before) onRefused()
    }

    fun signOut() {
        vault.clear()
        settings.update {
            it.copy(
                deviceId = null,
                lastDeviceId = it.deviceId ?: it.lastDeviceId,
                backupStarted = false,
                signedOut = false,
                signInEndsAtMs = null,
            )
        }
        onSignOut()
    }
}
