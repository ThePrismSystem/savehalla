package io.github.theprismsystem.savehalla.account

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class TokenVaultDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val vault = TokenVault(context)

    @After
    fun cleanUp() {
        vault.clear()
    }

    @Test
    fun damagedTokenFileReadsAsNoToken() {
        vault.save("rmm_device_token")
        val file = File(context.filesDir, "token.bin")
        file.writeBytes(byteArrayOf(DAMAGED_LENGTH) + file.readBytes().copyOfRange(1, file.length().toInt()))
        // No way back to the token: the player signs in again, and RomM calls go on without it.
        assertNull(TokenVault(context).load())
    }

    @Test
    fun tokenFileTooShortForItsTagReadsAsNoToken() {
        vault.save("rmm_device_token")
        val file = File(context.filesDir, "token.bin")
        file.writeBytes(file.readBytes().copyOfRange(0, SHORT_BYTES))
        assertNull(TokenVault(context).load())
    }

    @Test
    fun keyThatCantBeRecoveredReadsAsNoToken() {
        vault.save("rmm_device_token")
        // Trying again gets the same answer, so the player should sign in again.
        assertNull(TokenVault(context) { throw UnrecoverableKeyException("key gone") }.load())
    }

    @Test
    fun keystoreErrorIsAnErrorToRetry() {
        vault.save("rmm_device_token")
        val busy = TokenVault(context) { throw KeyStoreException("keystore not ready") }
        // Not a missing token, which would sign the player out.
        assertFailsWith<IOException> { busy.load() }
    }

    @Test
    fun roundTrips() {
        vault.save("rmm_device_token")
        assertEquals("rmm_device_token", TokenVault(context).load())
        val stored = File(context.filesDir, "token.bin").readBytes().decodeToString(throwOnInvalidSequence = false)
        assertFalse("rmm_device_token" in stored)
    }

    @Test
    fun clearRemoves() {
        vault.save("rmm_device_token")
        vault.clear()
        assertNull(vault.load())
        assertFalse(File(context.filesDir, "token.bin").exists())
    }

    /** As after a reset of the keystore. Signing in again must work, and not end the app each time. */
    @Test
    fun aKeyThatCantBeRecoveredMakesWayForANewOne() {
        val fresh = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        var asked = 0
        val broken = TokenVault(context) { if (asked++ == 0) throw UnrecoverableKeyException("key gone") else fresh }
        broken.save("rmm_device_token")
        assertEquals("rmm_device_token", broken.load())
    }

    @Test
    fun aKeystoreThatCantKeepTheTokenIsAnIoError() {
        assertFailsWith<IOException> { TokenVault(context) { throw KeyStoreException("not ready") }.save("t") }
        assertFailsWith<IOException> { TokenVault(context) { throw UnrecoverableKeyException("gone") }.save("t") }
    }

    private companion object {
        // A length byte of 0x80 or more reads as negative.
        const val DAMAGED_LENGTH: Byte = -128

        // The length byte, the 12-byte IV and less than GCM's 16-byte tag.
        const val SHORT_BYTES = 1 + 12 + 4
    }
}
