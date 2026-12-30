package io.github.theprismsystem.savehalla.core.settings

/** Where the RomM sign-in stands, worked out in one place from what [Settings] stores. */
sealed interface Account {
    val server: String?

    /** Never signed in, or signed out. [server] is the last one used, if any. */
    data class SignedOut(
        override val server: String?,
    ) : Account

    data class SignedIn(
        override val server: String,
        val deviceId: String,
        val scopes: Set<String>,
    ) : Account

    /** RomM stopped accepting the token. Nothing goes to RomM until the player signs in again. */
    data class TokenRefused(
        override val server: String?,
        val deviceId: String,
    ) : Account
}

/**
 * Whether a sign-in to [server] as [deviceId] is to another library than the last one. That is another
 * address, another account there, or a RomM with a new database. RomM gives the same account the same
 * device ID each time.
 */
fun Settings.isAnotherLibrary(
    server: String,
    deviceId: String,
): Boolean {
    val moved = serverUrl?.let { it.trimEnd('/') != server.trimEnd('/') } == true
    val last = this.deviceId ?: lastDeviceId
    return moved || (last != null && last != deviceId)
}
