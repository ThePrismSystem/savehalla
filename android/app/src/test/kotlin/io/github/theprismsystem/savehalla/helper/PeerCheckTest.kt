package io.github.theprismsystem.savehalla.helper

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PeerCheckTest {
    @Test
    fun onlyTheAppItselfIsAccepted() {
        assertTrue(accepts(peerUid = APP, appUid = APP))
    }

    @Test
    fun otherUidsAreRefused() {
        assertFalse(accepts(peerUid = APP + 1, appUid = APP))
        assertFalse(accepts(peerUid = SHELL, appUid = APP))
        assertFalse(accepts(peerUid = ROOT, appUid = APP))
        // The same app in another user is another UID.
        assertFalse(accepts(peerUid = APP + PER_USER, appUid = APP))
    }

    private companion object {
        const val APP = 10_194
        const val SHELL = 2_000
        const val ROOT = 0
        const val PER_USER = 100_000
    }
}
