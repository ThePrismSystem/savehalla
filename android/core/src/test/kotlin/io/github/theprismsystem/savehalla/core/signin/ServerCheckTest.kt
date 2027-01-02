package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.Heartbeat
import io.github.theprismsystem.savehalla.core.romm.RommException
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerCheckTest {
    private val asked = mutableListOf<String>()

    private fun find(
        typed: String = "https://romm.example/",
        heartbeat: (HttpUrl) -> Heartbeat,
    ) = runBlocking {
        ServerCheck.find(typed.toHttpUrl()) {
            asked += it.toString()
            heartbeat(it)
        }
    }

    private fun version(version: String) = find { Heartbeat(version, it) }

    private fun failing(e: RommException) = find { throw e }

    private val ok = ServerCheckResult.Ok("https://romm.example/".toHttpUrl())

    @Test
    fun ok552() {
        listOf("5.5.2", "5.5.0", "6.0.0-beta.1").forEach { assertEquals(ok, version(it), it) }
    }

    @Test
    fun tooOld540() {
        assertEquals(ServerCheckResult.TooOld("5.4.0"), version("5.4.0"))
    }

    @Test
    fun notRommWithoutVersion() {
        val unreadable = RommException.Http(200, "RomM sent an answer SaveHalla can't read")
        assertEquals(ServerCheckResult.NotRomm, failing(unreadable))
        assertEquals(ServerCheckResult.NotRomm, version(""))
        assertEquals(ServerCheckResult.NotRomm, failing(RommException.Http(404, null)))
    }

    @Test
    fun unknownVersionIsAccepted() {
        assertEquals(ok, version("development"))
    }

    @Test
    fun theAddressRommAnswersAtIsTheOneToUse() {
        val https = "https://romm.example/".toHttpUrl()
        assertEquals(ServerCheckResult.Ok(https), find("http://romm.example/") { Heartbeat("5.5.2", https) })
    }

    @Test
    fun anAddressOfOneOfRommsPagesLeadsToRomm() {
        val romm = "https://example.net/romm/".toHttpUrl()
        val found =
            find("https://example.net/romm/rom/12/") {
                if (it == romm) Heartbeat("5.5.2", it) else throw RommException.Http(200, "a web page")
            }
        assertEquals(ServerCheckResult.Ok(romm), found)
        assertEquals(
            listOf("rom/12/", "rom/", "").map { "https://example.net/romm/$it" },
            asked,
        )
    }

    @Test
    fun anOldRommAboveAPageIsNamed() {
        val found =
            find("https://romm.example/login/") {
                if (it.encodedPath == "/") Heartbeat("5.4.0", it) else throw RommException.Http(404, null)
            }
        assertEquals(ServerCheckResult.TooOld("5.4.0"), found)
    }

    @Test
    fun anAddressWithoutRommAnywhereIsNotRomm() {
        assertEquals(
            ServerCheckResult.NotRomm,
            find("https://example.net/a/b/") { throw RommException.Http(404, null) },
        )
        assertEquals(3, asked.size)
    }

    @Test
    fun anotherHostIsOnlyNamed() {
        val to = { url: String -> failing(RommException.Moved(url.toHttpUrl())) }
        assertEquals(
            ServerCheckResult.Elsewhere("https://www.example.net/romm/"),
            to("https://www.example.net/romm/api/heartbeat"),
        )
        // A sign-in page in front of RomM, and an address that is no longer encrypted.
        assertEquals(ServerCheckResult.NotRomm, to("https://auth.example.net/?rd=https://romm.example/api/heartbeat"))
        assertEquals(ServerCheckResult.NotRomm, to("http://romm.example/api/heartbeat"))
        assertEquals(ServerCheckResult.NotRomm, failing(RommException.Moved(null)))
        val plain = find("http://romm.lan/") { throw RommException.Moved("http://nas.lan/api/heartbeat".toHttpUrl()) }
        assertEquals(ServerCheckResult.Elsewhere("http://nas.lan/"), plain)
    }

    @Test
    fun aCertificateAndroidDoesNotTrustIsNotSilence() {
        val untrusted = SSLHandshakeException("no").apply { initCause(CertificateException("unknown authority")) }
        assertEquals(ServerCheckResult.Untrusted, failing(RommException.Unreachable(untrusted)))
        val otherName = RommException.Unreachable(SSLPeerUnverifiedException("romm.lan"))
        assertEquals(ServerCheckResult.Untrusted, failing(otherName))
        assertEquals(ServerCheckResult.Untrusted, ServerCheck.signInFailure(otherName))
        // A server that speaks no TLS at all can still be reached over http.
        val plain = RommException.Unreachable(SSLHandshakeException("connection closed"))
        assertEquals(ServerCheckResult.Unreachable, failing(plain))
    }

    @Test
    fun rommRefusalIsNotUnreachable() {
        // RomM answered: the device sign-in is off, or the token RomM wants isn't there.
        assertEquals(
            ServerCheckResult.Refused("RomM answered 403: Device sign-in is turned off"),
            ServerCheck.signInFailure(RommException.Http(403, "Device sign-in is turned off")),
        )
        assertEquals(
            ServerCheckResult.Unreachable,
            ServerCheck.signInFailure(RommException.Unreachable(IOException("timeout"))),
        )
        assertEquals(
            ServerCheckResult.Refused("RomM didn't accept this device's sign-in"),
            ServerCheck.signInFailure(RommException.Unauthorized()),
        )
    }

    @Test
    fun unreachableOnException() {
        assertEquals(ServerCheckResult.Unreachable, failing(RommException.Unreachable(IOException("refused"))))
    }
}
