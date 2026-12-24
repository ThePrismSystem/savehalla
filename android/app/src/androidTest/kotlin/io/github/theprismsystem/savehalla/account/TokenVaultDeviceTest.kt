package io.github.theprismsystem.savehalla.account

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.KeyStoreException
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

    private companion object {
        // A length byte of 0x80 or more reads as negative.
        const val DAMAGED_LENGTH: Byte = -128
    }
}
