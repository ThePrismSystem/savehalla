package io.github.theprismsystem.savehalla.account

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.isAnotherServer
import io.github.theprismsystem.savehalla.core.signin.SignInResult
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * The signed-in RomM account: the token in [vault], the server and device in [settings]. Signing in
 * to another server than before calls [onNewServer] first, to forget the old server's games;
 * signing out calls [onSignOut], to stop work that would go on calling RomM; [onSignedIn] hears of
 * the settings after each sign-in, so closes skipped while signed out can be backed up.
 */
class AccountRepository(
    private val settings: JsonFileStore<Settings>,
    private val vault: TokenStore,
    private val onSignOut: () -> Unit = {},
    private val onSignedIn: (Settings) -> Unit = {},
    private val onNewServer: () -> Unit = {},
) {
    fun token(): String? = vault.load()

    fun signIn(
        result: SignInResult.SignedIn,
        server: String,
        deviceName: String,
    ) {
        if (settings.read().account.isAnotherServer(server)) onNewServer()
        vault.save(result.token)
        val signedIn =
            settings.update {
                it.copy(
                    serverUrl = server,
                    deviceName = deviceName,
                    deviceId = result.deviceId,
                    signedOut = false,
                    scopes = result.scopes,
                    uploadGames = it.uploadGames && SignInScopes.allowUploads(result.scopes),
                )
            }
        onSignedIn(signedIn)
    }

    /** RomM refused the token; uploads stop until the player signs in again. */
    fun markSignedOut() {
        settings.update { it.copy(signedOut = true) }
    }

    fun signOut() {
        vault.clear()
        settings.update { it.copy(deviceId = null, backupStarted = false, signedOut = false) }
        onSignOut()
    }
}
