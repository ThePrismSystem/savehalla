package io.github.theprismsystem.savehalla.account

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.signin.SignInResult
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountRepositoryTest {
    private class MemoryTokens : TokenStore {
        var token: String? = null

        var isFull = false

        override fun seal(token: String): () -> Unit {
            if (isFull) throw IOException("no space")
            return { this.token = token }
        }

        override fun load() = token

        override fun clear() {
            token = null
        }
    }

    private val dir: File = Files.createTempDirectory("account").toFile()
    private val settings = JsonFileStore(File(dir, "settings.json"), Settings.serializer()) { Settings() }
    private val tokens = MemoryTokens()
    private val account = AccountRepository(settings, tokens)

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun signInStoresTokenAndDevice() {
        account.signIn(SignInResult.SignedIn("tok", "dev-1", setOf("roms.read")), "https://romm.example.net", "Thor")
        assertEquals("tok", account.token())
        val stored = settings.read()
        assertEquals("https://romm.example.net", stored.serverUrl)
        assertEquals("Thor", stored.deviceName)
        assertEquals("dev-1", stored.deviceId)
        assertFalse(stored.signedOut)
    }

    @Test
    fun signingInAgainBacksUpWhatWaited() {
        val seen = mutableListOf<Settings>()
        val account = AccountRepository(settings, tokens, onSignedIn = { seen += it })
        settings.update { it.copy(backupStarted = true, watched = setOf("org.dolphinemu.dolphinemu")) }
        account.signIn(SignInResult.SignedIn("tok", "dev-1", setOf("roms.read")), "https://a.example", "Thor")
        account.markSignedOut()
        // Closes seen while RomM refused the token were skipped. The new sign-in hears of the
        // settings that back them up.
        account.signIn(SignInResult.SignedIn("tok2", "dev-1", setOf("roms.read")), "https://a.example", "Thor")
        assertEquals(2, seen.size)
        assertTrue(seen.last().backsUp("org.dolphinemu.dolphinemu"))
    }

    @Test
    fun signOutCancelsGameUploads() {
        var cancelled = 0
        val account = AccountRepository(settings, tokens, onSignOut = { cancelled++ })
        settings.update { it.copy(uploadGames = true) }
        account.signIn(
            SignInResult.SignedIn("tok", "dev-1", setOf("roms.read", "roms.write")),
            "https://a.example",
            "Thor",
        )
        account.signOut()
        assertEquals(1, cancelled)
        // The game upload job checks this before each run. uploadGames alone would let it go on.
        assertNull(settings.read().signedIn)
    }

    @Test
    fun signingInToAnotherServerClearsItsData() {
        var forgotten = 0
        val account =
            AccountRepository(settings, tokens) { change ->
                // Until the change is made, the old server's work still has its token.
                assertEquals("tok", account.tokenFor("https://a.example.net/"))
                forgotten++
                change()
            }
        val signedIn = SignInResult.SignedIn("tok", "dev-1", setOf("roms.read"))
        account.signIn(signedIn, "https://a.example.net", "Thor")
        account.signIn(signedIn, "https://a.example.net/", "Thor")
        assertEquals(0, forgotten)
        account.signIn(signedIn.copy(token = "tok-b"), "https://b.example.net", "Thor")
        assertEquals(1, forgotten)
        assertEquals("https://b.example.net", settings.read().serverUrl)
        assertEquals("tok-b", account.tokenFor("https://b.example.net"))
        assertNull(account.tokenFor("https://a.example.net/"))
    }

    @Test
    fun anotherAccountOrARebuiltRommAtTheSameAddressClearsTheData() {
        var forgotten = 0
        val account =
            AccountRepository(settings, tokens) { change ->
                forgotten++
                change()
            }
        val signedIn = SignInResult.SignedIn("tok", "dev-1", setOf("roms.read"))
        account.signIn(signedIn, "https://a.example.net", "Thor")
        // RomM gives the same account the same device again.
        account.signOut()
        account.signIn(signedIn, "https://a.example.net", "Thor")
        assertEquals(0, forgotten)
        // Signed out first, as for another account.
        account.signOut()
        account.signIn(signedIn.copy(deviceId = "dev-2"), "https://a.example.net", "Thor")
        assertEquals(1, forgotten)
        // The token was refused, as after RomM's database was made anew.
        account.markSignedOut()
        account.signIn(signedIn.copy(deviceId = "dev-3"), "https://a.example.net", "Thor")
        assertEquals(2, forgotten)
    }

    @Test
    fun signInKeepsWhatRommAllowed() {
        account.signIn(
            SignInResult.SignedIn("tok", "dev-1", setOf("roms.read", "roms.write")),
            "https://romm.example.net",
            "Thor",
        )
        assertEquals(setOf("roms.read", "roms.write"), settings.read().scopes)
    }

    @Test
    fun uploadsStopWhenANewSignInMayNotWriteGames() {
        settings.update { it.copy(uploadGames = true) }
        account.signIn(SignInResult.SignedIn("tok", "dev-1", setOf("roms.read")), "https://romm.example.net", "Thor")
        assertFalse(settings.read().uploadGames)
    }

    @Test
    fun uploadsStayOnWhenANewSignInMayWriteGames() {
        settings.update { it.copy(uploadGames = true) }
        account.signIn(SignInResult.SignedIn("tok", "dev-1", setOf("roms.write")), "https://romm.example.net", "Thor")
        assertTrue(settings.read().uploadGames)
    }

    @Test
    fun markSignedOutKeepsTheDevice() {
        account.signIn(SignInResult.SignedIn("tok", "dev-1", setOf("roms.read")), "https://romm.example.net", "Thor")
        account.markSignedOut()
        assertTrue(settings.read().signedOut)
        assertEquals("dev-1", settings.read().deviceId)
    }

    @Test
    fun signInAgainClearsSignedOut() {
        account.markSignedOut()
        account.signIn(SignInResult.SignedIn("new", "dev-2", setOf("roms.read")), "https://romm.example.net", "Thor")
        assertFalse(settings.read().signedOut)
        assertEquals("new", account.token())
    }

    @Test
    fun signOutClearsTokenDeviceAndBackupStarted() {
        account.signIn(SignInResult.SignedIn("tok", "dev-1", setOf("roms.read")), "https://romm.example.net", "Thor")
        settings.update { it.copy(backupStarted = true, keepVersions = 5) }
        account.signOut()
        assertNull(account.token())
        val stored = settings.read()
        assertNull(stored.deviceId)
        assertFalse(stored.backupStarted)
        assertEquals(5, stored.keepVersions)
        assertEquals("https://romm.example.net", stored.serverUrl)
    }

    @Test
    fun aRefusedTokenIsHeardOfOnce() {
        var refused = 0
        val account = AccountRepository(settings, tokens, onRefused = { refused++ })
        repeat(2) { account.markSignedOut() }
        assertEquals(1, refused)
        assertTrue(settings.read().signedOut)
    }

    /** The same RomM, now over https. Starting over would drop the player's answers and what is synced. */
    @Test
    fun theSameServerOverHttpsIsNoNewServer() {
        var changes = 0
        val account =
            AccountRepository(settings, tokens, onNewServer = {
                changes++
                it()
            })
        val signedIn = SignInResult.SignedIn("tok", "dev-1", setOf("roms.read"), endsAtMs = 99)
        account.signIn(signedIn, "http://romm.example/", "Thor")
        account.signIn(signedIn, "https://romm.example/", "Thor")
        assertEquals(0, changes)
        assertEquals("https://romm.example/", settings.read().serverUrl)
        assertEquals(99, settings.read().signInEndsAtMs)
        // Another account, host or way back to http can be another library.
        account.signIn(signedIn, "http://romm.example/", "Thor")
        account.signIn(signedIn.copy(deviceId = "dev-2"), "https://romm.example/", "Thor")
        account.signIn(signedIn.copy(deviceId = "dev-2"), "https://other.example/", "Thor")
        assertEquals(3, changes)
        account.signOut()
        assertEquals(null, settings.read().signInEndsAtMs)
    }

    @Test
    fun aSignInThatCantBeKeptLeavesTheOldServerAsItWas() {
        var changes = 0
        val account =
            AccountRepository(settings, tokens, onNewServer = {
                // Until here, the old server's requests must not get the new token.
                assertEquals("tok", tokens.token)
                changes++
                it()
            })
        account.signIn(SignInResult.SignedIn("tok", "dev-1", setOf("roms.read")), "https://a.example", "Thor")
        val other = SignInResult.SignedIn("tok2", "dev-9", setOf("roms.read"))
        tokens.isFull = true
        assertFailsWith<IOException> { account.signIn(other, "https://b.example", "Thor") }
        assertEquals(0, changes)
        assertEquals("tok", account.tokenFor("https://a.example"))
        tokens.isFull = false
        account.signIn(other, "https://b.example", "Thor")
        assertEquals(1, changes)
        assertEquals("tok2", account.tokenFor("https://b.example"))
    }
}
