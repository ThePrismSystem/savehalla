package io.github.theprismsystem.savehalla.core.signin

import kotlin.test.Test
import kotlin.test.assertEquals

class ServerAddressTest {
    private fun candidates(typed: String) = ServerAddress.candidates(typed).map { it.toString() }

    @Test
    fun noSchemeTriesHttpsThenHttp() {
        assertEquals(listOf("https://romm.lan:8080/", "http://romm.lan:8080/"), candidates("romm.lan:8080"))
    }

    @Test
    fun givenSchemeIsKept() {
        assertEquals(listOf("http://192.168.1.5:8080/"), candidates("http://192.168.1.5:8080"))
        assertEquals(listOf("https://romm.example/"), candidates("HTTPS://romm.example"))
    }

    @Test
    fun spacesAndTrailingSlashGo() {
        assertEquals(listOf("https://romm.example/"), candidates("  https://romm.example/  "))
    }

    @Test
    fun subpathIsKept() {
        assertEquals(listOf("https://example.net/romm/"), candidates("https://example.net/romm"))
    }

    @Test
    fun unusableTextGivesNothing() {
        assertEquals(emptyList(), candidates(""))
        assertEquals(emptyList(), candidates("not an address"))
        assertEquals(emptyList(), candidates("ftp://romm.example"))
    }
}
