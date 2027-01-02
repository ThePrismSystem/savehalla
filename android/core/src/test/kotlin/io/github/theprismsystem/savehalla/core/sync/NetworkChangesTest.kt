package io.github.theprismsystem.savehalla.core.sync

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetworkChangesTest {
    @Test
    fun onlyAnotherNetworkIsWorthATry() {
        val changes = NetworkChanges(HOME)
        assertFalse(changes.isWorthATry(HOME, captive = false, nowMs = 0))
        assertTrue(changes.isWorthATry(AWAY, captive = false, nowMs = 1))
        assertFalse(changes.isWorthATry(AWAY, captive = false, nowMs = LATER))
        assertTrue(changes.isWorthATry(HOME, captive = false, nowMs = LATER))
    }

    @Test
    fun aNetworkWithASignInCountsOnceThePlayerIsThrough() {
        val changes = NetworkChanges(null)
        assertFalse(changes.isWorthATry(AWAY, captive = true, nowMs = 0))
        assertTrue(changes.isWorthATry(AWAY, captive = false, nowMs = 1))
    }

    /** Android hands out the network some seconds before it finds the sign-in page. */
    @Test
    fun aTryBeforeTheSignInPageShowedDoesntCount() {
        val changes = NetworkChanges(null)
        assertTrue(changes.isWorthATry(AWAY, captive = false, nowMs = 0))
        assertFalse(changes.isWorthATry(AWAY, captive = true, nowMs = 1))
        assertTrue(changes.isWorthATry(AWAY, captive = false, nowMs = 2))
    }

    /** Each try starts the waits over, which would never grow on a device that hops between networks. */
    @Test
    fun aDeviceThatHopsIsNotTriedAtEachHop() {
        val changes = NetworkChanges(null)
        assertTrue(changes.isWorthATry(HOME, captive = false, nowMs = 0))
        assertFalse(changes.isWorthATry(AWAY, captive = false, nowMs = NetworkChanges.EVERY_MS - 1))
        assertTrue(changes.isWorthATry(HOME, captive = false, nowMs = NetworkChanges.EVERY_MS))
    }

    private companion object {
        const val HOME = 1L
        const val AWAY = 2L
        const val LATER = NetworkChanges.EVERY_MS + 1
    }
}
