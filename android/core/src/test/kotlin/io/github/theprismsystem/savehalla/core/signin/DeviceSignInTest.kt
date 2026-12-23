package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import io.github.theprismsystem.savehalla.core.romm.TokenPoll
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceSignInTest {
    private var now = 0L
    private val polledAt = mutableListOf<Long>()

    private inner class FakeAuth(
        private val polls: List<TokenPoll>,
        private val code: DeviceCode = CODE,
    ) : DeviceAuth {
        var started: List<String>? = null

        override suspend fun startDeviceSignIn(
            identifier: String,
            name: String,
            clientVersion: String,
            scopes: List<String>,
        ): DeviceCode {
            started = listOf(identifier, name, clientVersion) + scopes
            return code
        }

        override suspend fun pollDeviceToken(deviceCode: String): TokenPoll {
            polledAt += now
            return polls.getOrElse(polledAt.size - 1) { TokenPoll.Pending }
        }
    }

    private fun signIn(auth: DeviceAuth) = DeviceSignIn(auth, sleep = { now += it }, now = { now })

    @Test
    fun grantedAfterTwoPendingPolls() =
        runBlocking {
            val auth =
                FakeAuth(
                    listOf(
                        TokenPoll.Pending,
                        TokenPoll.Pending,
                        TokenPoll.Granted("tok", "dev", null, setOf("roms.write")),
                    ),
                )
            val result = signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {}
            assertEquals(SignInResult.SignedIn("tok", "dev", setOf("roms.write")), result)
            assertEquals(listOf(5_000L, 10_000L, 15_000L), polledAt)
            assertEquals(listOf("id-1", "Thor", "0.1.0") + SCOPES, auth.started)
        }

    @Test
    fun slowDownAddsFiveSeconds() =
        runBlocking {
            val auth =
                FakeAuth(
                    listOf(
                        TokenPoll.SlowDown,
                        TokenPoll.Pending,
                        TokenPoll.Granted("tok", "dev", null, setOf("roms.write")),
                    ),
                )
            signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {}
            assertEquals(listOf(5_000L, 15_000L, 25_000L), polledAt)
        }

    @Test
    fun deniedStops() =
        runBlocking {
            val auth =
                FakeAuth(
                    listOf(
                        TokenPoll.Pending,
                        TokenPoll.Denied,
                        TokenPoll.Granted("tok", "dev", null, setOf("roms.write")),
                    ),
                )
            assertEquals(SignInResult.Denied, signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {})
            assertEquals(2, polledAt.size)
        }

    @Test
    fun expiredStops() =
        runBlocking {
            val auth = FakeAuth(listOf(TokenPoll.Expired))
            assertEquals(SignInResult.Expired, signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {})
        }

    @Test
    fun expiresAtDeadline() =
        runBlocking {
            val auth = FakeAuth(emptyList(), CODE.copy(expiresIn = 30))
            assertEquals(SignInResult.Expired, signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {})
            assertEquals(listOf(5_000L, 10_000L, 15_000L, 20_000L, 25_000L), polledAt)
            assertEquals(30_000L, now)
        }

    @Test
    fun reportsCodeOnce() =
        runBlocking {
            val codes = mutableListOf<DeviceCode>()
            val auth = FakeAuth(listOf(TokenPoll.Pending, TokenPoll.Granted("tok", "dev", null, setOf("roms.write"))))
            signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) { codes += it }
            assertEquals(listOf(CODE), codes)
        }

    private companion object {
        val SCOPES = listOf("me.read", "roms.write")
        val CODE = DeviceCode("dc", "ABCD-EFGH", "/pair", "/pair?code=ABCD-EFGH", 600, 5)
    }
}
