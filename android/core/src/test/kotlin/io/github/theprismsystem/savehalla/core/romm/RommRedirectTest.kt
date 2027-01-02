package io.github.theprismsystem.savehalla.core.romm

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.IOException
import java.net.InetAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a proxy, a redirect or a certificate between this device and RomM does to a request. */
class RommRedirectTest {
    private val server = MockWebServer().also { it.start() }
    private val client = RommClient(server.url("/"), { TOKEN }, OkHttpClient())

    @AfterTest
    fun cleanUp() = server.close()

    private fun answer(
        code: Int,
        body: String,
    ) = server.enqueue(MockResponse(code = code, body = body))

    private val certificate = HeldCertificate.Builder().addSubjectAlternativeName(server.hostName).build()

    private fun MockWebServer.useTls() =
        useHttps(
            HandshakeCertificates
                .Builder()
                .heldCertificate(certificate)
                .build()
                .sslSocketFactory(),
        )

    private fun trusting(): OkHttpClient =
        HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build().let {
            OkHttpClient.Builder().sslSocketFactory(it.sslSocketFactory(), it.trustManager).build()
        }

    private fun redirect(
        code: Int,
        to: String,
    ) = server.enqueue(
        MockResponse
            .Builder()
            .code(code)
            .setHeader("Location", to)
            .build(),
    )

    /** As a proxy that only takes http to send on to https. */
    @Test
    fun aRedirectToHttpsGivesTheAddressToUse() =
        runBlocking {
            MockWebServer().use { secure ->
                secure.useTls()
                secure.start()
                listOf(301, 302, 307, 308).forEach { code ->
                    redirect(code, "${secure.url("/api/heartbeat")}")
                    secure.enqueue(MockResponse(body = """{"SYSTEM":{"VERSION":"5.5.2"}}"""))
                    val found = RommClient(server.url("/"), { TOKEN }, trusting()).heartbeat()
                    assertEquals(Heartbeat("5.5.2", secure.url("/")), found, "$code")
                    // The token waits until the address is known.
                    assertNull(server.takeRequest().headers["Authorization"])
                    assertNull(secure.takeRequest().headers["Authorization"])
                }
            }
        }

    @Test
    fun aHeartbeatGoesNoFurtherThanTheHost() =
        runBlocking<Unit> {
            redirect(302, "http://other.invalid/api/heartbeat")
            assertEquals("other.invalid", assertFailsWith<RommException.Moved> { client.heartbeat() }.to?.host)
            repeat(5) { redirect(302, "/api/heartbeat") }
            assertFailsWith<RommException.Moved> { client.heartbeat() }
            // A redirect that doesn't say where is an answer.
            answer(302, "")
            assertFailsWith<RommException.Moved> { client.heartbeat() }
        }

    @Test
    fun aHeartbeatIsNotTakenFromHttpsToHttp() =
        runBlocking<Unit> {
            MockWebServer().use { secure ->
                secure.useTls()
                secure.start()
                secure.enqueue(
                    MockResponse
                        .Builder()
                        .code(302)
                        .setHeader("Location", "${server.url("/api/heartbeat")}")
                        .build(),
                )
                val there = RommClient(secure.url("/"), { TOKEN }, trusting())
                assertFailsWith<RommException.Moved> { there.heartbeat() }
                assertEquals(0, server.requestCount)
            }
        }

    @Test
    fun aPageThatTheHeartbeatLeadsToIsNotRomm() =
        runBlocking<Unit> {
            redirect(302, "/sign-in")
            answer(200, "<html></html>")
            assertFailsWith<RommException.Http> { client.heartbeat() }
        }

    /** Neither the token nor a save or a device code goes to another server, and the sign-in stays. */
    @Test
    fun aRequestIsNotTakenToAnotherServer() =
        runBlocking<Unit> {
            MockWebServer().use { other ->
                other.start()
                redirect(307, "${other.url("/api/platforms")}")
                val moved = assertFailsWith<RommException.Moved> { client.platforms() }
                assertEquals(other.port, moved.to?.port)
                redirect(307, "${other.url("/api/auth/device/token")}")
                assertFailsWith<RommException.Moved> { client.pollDeviceToken("dc") }
                redirect(308, "https://${server.hostName}/api/platforms")
                assertFailsWith<RommException.Moved> { client.platforms() }
                assertEquals(0, other.requestCount)
            }
        }

    @Test
    fun aRedirectOnTheSameServerIsFollowedWithTheToken() =
        runBlocking {
            redirect(307, "/api/platforms/")
            answer(200, "[]")
            assertEquals(emptyList(), client.platforms())
            server.takeRequest()
            assertEquals("Bearer $TOKEN", server.takeRequest().headers["Authorization"])
        }

    @Test
    fun aFirewallsRefusalIsNotRomms() =
        runBlocking<Unit> {
            answer(403, "<html>Access denied</html>")
            assertFailsWith<RommException.Blocked> { client.platforms() }
            answer(403, """{"detail":"Forbidden"}""")
            assertFailsWith<RommException.Unauthorized> { client.platforms() }
            answer(401, "<html></html>")
            assertFailsWith<RommException.Unauthorized> { client.platforms() }
        }

    @Test
    fun aCertificateNobodyVouchesForIsToldApart() =
        runBlocking {
            MockWebServer().use { secure ->
                secure.useTls()
                secure.start()
                val e =
                    assertFailsWith<RommException.Unreachable> {
                        RommClient(
                            secure.url("/"),
                            { null },
                            OkHttpClient.Builder().dns(closedFirst).build(),
                        ).heartbeat()
                    }
                assertTrue(e.isUntrusted)
                assertFalse(RommException.Unreachable(IOException("down")).isUntrusted)
            }
        }

    private companion object {
        const val TOKEN = "rmm_device_token"

        /** A server with two addresses, where nothing listens on the first. */
        val closedFirst = Dns { listOf(InetAddress.getByName("127.0.0.2"), InetAddress.getByName("127.0.0.1")) }
    }
}
