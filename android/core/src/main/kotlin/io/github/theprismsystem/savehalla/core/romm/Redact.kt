package io.github.theprismsystem.savehalla.core.romm

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Takes the server's address and the token out of text before it is logged or shown. */
object Redact {
    fun line(
        text: String,
        server: String?,
        token: String?,
    ): String {
        var out = text
        if (!token.isNullOrEmpty()) out = out.replace(token, "<token>")
        serverForms(server).forEach { out = out.replace(it, "<server>") }
        return out
    }

    /** The address as typed, then with the scheme dropped, then the host alone: longest first. */
    private fun serverForms(server: String?): List<String> {
        if (server.isNullOrBlank()) return emptyList()
        val trimmed = server.trim().trimEnd('/')
        val url = trimmed.toHttpUrlOrNull()
        val withoutScheme = trimmed.substringAfter("://")
        return listOfNotNull(trimmed, withoutScheme, url?.host).filter { it.isNotEmpty() }.distinct()
    }
}
