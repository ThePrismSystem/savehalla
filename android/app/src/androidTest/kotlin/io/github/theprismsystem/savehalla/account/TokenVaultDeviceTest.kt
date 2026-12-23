package io.github.theprismsystem.savehalla.account

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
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
}
