package io.github.theprismsystem.savehalla.work

import android.net.NetworkCapabilities
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.NetworkType
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Which networks Android starts a sync on. */
@RunWith(AndroidJUnit4::class)
class SyncNetworkDeviceTest {
    @Test
    fun aSyncNeedsNeitherTheInternetNorANetworkWithoutAVpn() {
        val constraints = rommNetwork()
        // WorkManager would add what Android asks for with a type.
        assertEquals(NetworkType.NOT_REQUIRED, constraints.requiredNetworkType)
        val request = assertNotNull(constraints.requiredNetworkRequest)
        assertTrue(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertFalse(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        assertFalse(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))
    }
}
