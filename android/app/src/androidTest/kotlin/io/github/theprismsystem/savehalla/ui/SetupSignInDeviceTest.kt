package io.github.theprismsystem.savehalla.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.signin.ServerCheckResult
import io.github.theprismsystem.savehalla.ui.setup.SetupSignIn
import io.github.theprismsystem.savehalla.ui.setup.SignInUi
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

@RunWith(AndroidJUnit4::class)
class SetupSignInDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = ServerSocket(0, BACKLOG, InetAddress.getByName(HOST))

    /** The first byte of each connection: a TLS handshake for https, a request line for http. */
    private val firstBytes = CopyOnWriteArrayList<Int>()

    private val listener =
        thread(isDaemon = true) {
            try {
                while (true) {
                    server.accept().use { socket ->
                        val first = socket.getInputStream().read()
                        firstBytes += first
                        // https gets its connection closed; http gets an answer that isn't RomM's.
                        if (first == 'G'.code) socket.getOutputStream().write(NOT_ROMM.toByteArray())
                    }
                }
            } catch (_: IOException) {
                // The test closed the server.
            }
        }

    private val signIn = SetupSignIn(SyncGraph.get(context), scope, "test device", null, { emptyList() }, {})

    @After
    fun cleanUp() {
        server.close()
        listener.join(WAIT_MS)
        scope.cancel()
    }

    @Test
    fun httpsFailureOffersHttpBeforeTryingIt() {
        val typed = "$HOST:${server.localPort}"
        signIn.address(typed)
        signIn.check()
        val offered = settled()
        assertEquals(ServerCheckResult.Unreachable, offered.error)
        assertEquals("http://$typed/", offered.httpOffer)
        assertTrue(
            firstBytes.isNotEmpty() && firstBytes.all { it == TLS_HANDSHAKE },
            "tried before asking: $firstBytes",
        )
        signIn.useHttp()
        val tried = settled()
        assertTrue('G'.code in firstBytes, "http wasn't tried: $firstBytes")
        assertNull(tried.httpOffer)
    }

    private fun settled(): SignInUi.Address {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            val state = signIn.state.value
            if (state is SignInUi.Address && !state.checking) return state
            Thread.sleep(POLL_MS)
        }
        fail("still checking: ${signIn.state.value}")
    }

    @Test
    fun aChangedAddressEndsTheCheckUnderWay() {
        val typed = "$HOST:${server.localPort}"
        signIn.address(typed)
        signIn.check()
        signIn.address("other.example")
        // Long enough for the first check to have shown its answer.
        val deadline = System.currentTimeMillis() + SETTLE_MS
        while (System.currentTimeMillis() < deadline) {
            assertEquals(SignInUi.Address("other.example"), signIn.state.value)
            Thread.sleep(POLL_MS)
        }
    }

    private companion object {
        const val BACKLOG = 8

        // Android's loopback address is ::1, and the typed address is an IPv4 one.
        const val HOST = "127.0.0.1"
        const val TLS_HANDSHAKE = 0x16
        const val WAIT_MS = 20_000L
        const val POLL_MS = 50L
        const val SETTLE_MS = 2_000L
        const val NOT_ROMM = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
    }
}
