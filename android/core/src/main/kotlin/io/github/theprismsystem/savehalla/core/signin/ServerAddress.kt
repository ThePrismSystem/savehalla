package io.github.theprismsystem.savehalla.core.signin

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Turns the RomM address the player typed into the addresses to try, in order. */
object ServerAddress {
    private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    /** An address with a scheme is tried as it is; one without is tried with https, then http. */
    fun candidates(typed: String): List<HttpUrl> {
        val text = typed.trim().trimEnd('/')
        if (text.isEmpty() || text.any { it.isWhitespace() }) return emptyList()
        val withScheme = if (SCHEME.containsMatchIn(text)) listOf(text) else listOf("https://$text", "http://$text")
        return withScheme.mapNotNull { address ->
            address.toHttpUrlOrNull()?.let { it.newBuilder().addPathSegment("").build() }
        }
    }
}
