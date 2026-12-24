package io.github.theprismsystem.savehalla.core.settings

/** Where the RomM sign-in stands, worked out in one place from what [Settings] stores. */
sealed interface Account {
    val server: String?

    /** Never signed in, or signed out; [server] is the last one used, if any. */
    data class SignedOut(
        override val server: String?,
    ) : Account

    data class SignedIn(
        override val server: String,
        val deviceId: String,
        val scopes: Set<String>,
    ) : Account

    /** RomM stopped accepting the token; nothing goes to RomM until the player signs in again. */
    data class TokenRefused(
        override val server: String?,
        val deviceId: String,
    ) : Account
}

/** Whether [server] is another RomM than the one this account last used. */
fun Account.isAnotherServer(server: String): Boolean =
    this.server?.let { it.trimEnd('/') != server.trimEnd('/') } == true
