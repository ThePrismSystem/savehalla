package io.github.theprismsystem.savehalla.core.romm

import kotlin.test.Test
import kotlin.test.assertEquals

class RedactTest {
    @Test
    fun replacesServerWithAndWithoutScheme() {
        val line =
            "GET https://romm.example.net:8443/api/roms failed; romm.example.net:8443 refused; " +
                "host romm.example.net"
        assertEquals(
            "GET <server>/api/roms failed; <server> refused; host <server>",
            Redact.line(line, "https://romm.example.net:8443/", null),
        )
    }

    @Test
    fun replacesToken() {
        assertEquals(
            "Authorization: Bearer <token>",
            Redact.line("Authorization: Bearer rmm_abc123", null, "rmm_abc123"),
        )
    }

    @Test
    fun replacesBoth() {
        assertEquals("<server> <token>", Redact.line("http://10.0.0.5 rmm_t", "http://10.0.0.5", "rmm_t"))
    }

    @Test
    fun leavesOtherTextAlone() {
        val line = "Uploaded Luigi's Mansion to RomM"
        assertEquals(line, Redact.line(line, "https://romm.example.net", "rmm_abc"))
    }

    @Test
    fun nullsAreNoOps() {
        assertEquals("text", Redact.line("text", null, null))
        assertEquals("text", Redact.line("text", "", ""))
    }
}
