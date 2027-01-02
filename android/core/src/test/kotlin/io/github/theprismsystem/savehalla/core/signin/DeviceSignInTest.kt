package io.github.theprismsystem.savehalla.core.signin

import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.TokenPoll
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DeviceSignInTest {
    private var now = 0L
    private val polledAt = mutableListOf<Long>()

    private inner class FakeAuth(
        private val polls: List<TokenPoll>,
        private val code: DeviceCode = CODE,
        /** Errors by poll, counted from 1. */
        private val failures: Map<Int, RommException> = emptyMap(),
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
            failures[polledAt.size]?.let { throw it }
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
                        TokenPoll.Granted("tok", "dev", null, GRANTED),
                    ),
                )
            val result = signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {}
            assertEquals(SignInResult.SignedIn("tok", "dev", GRANTED), result)
            assertEquals(listOf(5_000L, 10_000L, 15_000L), polledAt)
            assertEquals(listOf("id-1", "Thor", "0.1.0") + SCOPES, auth.started)
        }

    @Test
    fun oneFailedPollKeepsWaiting() =
        runBlocking {
            // The player approved in the browser. A blip on the next poll mustn't throw that away.
            val down = RommException.Unreachable(IOException("wifi dropped"))
            val granted = TokenPoll.Granted("tok", "dev", null, GRANTED)
            val auth = FakeAuth(listOf(TokenPoll.Pending, TokenPoll.Pending, granted), failures = mapOf(2 to down))
            assertEquals(
                SignInResult.SignedIn("tok", "dev", GRANTED),
                signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {},
            )
        }

    @Test
    fun pollRommRefusesEndsTheSignIn() =
        runBlocking<Unit> {
            val auth = FakeAuth(listOf(TokenPoll.Pending), failures = mapOf(1 to RommException.Http(400, "bad code")))
            assertFailsWith<RommException.Http> { signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {} }
        }

    @Test
    fun slowDownAddsFiveSeconds() =
        runBlocking {
            val auth =
                FakeAuth(
                    listOf(
                        TokenPoll.SlowDown,
                        TokenPoll.Pending,
                        TokenPoll.Granted("tok", "dev", null, GRANTED),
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
                        TokenPoll.Granted("tok", "dev", null, GRANTED),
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
            val auth = FakeAuth(listOf(TokenPoll.Pending, TokenPoll.Granted("tok", "dev", null, GRANTED)))
            signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) { codes += it }
            assertEquals(listOf(CODE), codes)
        }

    private companion object {
        val SCOPES = SignInScopes.of(uploadGames = true)
        val GRANTED = SCOPES.toSet()
        val CODE = DeviceCode("dc", "ABCD-EFGH", "/pair?code=ABCD-EFGH", 600, 5)
    }

    private fun result(vararg polls: TokenPoll) =
        runBlocking {
            polledAt.clear()
            signIn(FakeAuth(polls.toList())).run("id-1", "Thor", "0.1.0", SCOPES) {}
        }

    @Test
    fun aSignInThatCannotSyncNamesWhatIsMissing() {
        val some = GRANTED - setOf("assets.write", "devices.read")
        assertEquals(
            SignInResult.Lacks(listOf("assets.write", "devices.read")),
            result(TokenPoll.Granted("tok", "dev", null, some)),
        )
        // Uploading games is the player's choice.
        val withoutGames = GRANTED - "roms.write"
        val signedIn = SignInResult.SignedIn("tok", "dev", withoutGames)
        assertEquals(signedIn, result(TokenPoll.Granted("tok", "dev", null, withoutGames)))
    }

    @Test
    fun theEndOfTheSignInIsKept() {
        val granted = TokenPoll.Granted("tok", "dev", "2027-02-01T00:00:00+00:00", GRANTED)
        assertEquals(SignInResult.SignedIn("tok", "dev", GRANTED, 1_801_440_000_000), result(granted))
        assertEquals(SignInResult.SignedIn("tok", "dev", GRANTED), result(granted.copy(expiresAt = "soon")))
    }

    @Test
    fun tooManyPollsSlowItDown() =
        runBlocking {
            val auth =
                FakeAuth(
                    listOf(TokenPoll.Pending, TokenPoll.Granted("tok", "dev", null, GRANTED)),
                    failures = mapOf(1 to RommException.Http(429, null)),
                )
            assertEquals(
                SignInResult.SignedIn("tok", "dev", GRANTED),
                signIn(auth).run("id-1", "Thor", "0.1.0", SCOPES) {},
            )
            assertEquals(listOf(5_000L, 15_000L), polledAt)
        }
}
