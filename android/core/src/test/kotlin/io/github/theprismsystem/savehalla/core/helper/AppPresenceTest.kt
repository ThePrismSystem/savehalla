package io.github.theprismsystem.savehalla.core.helper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppPresenceTest {
    private var lookup: PackagesList.Lookup = PackagesList.Lookup.Found(10_100)
    private val app = AppPresence(10_100) { lookup }

    @Test
    fun anUninstalledAppHasNoUid() {
        assertEquals(10_100, app.uid())
        lookup = PackagesList.Lookup.NotInstalled
        assertEquals(null, app.uid())
        lookup = PackagesList.Lookup.Unreadable("busy")
        assertEquals(null, app.uid())
    }

    @Test
    fun aListThatCantBeReadChangesNothing() {
        lookup = PackagesList.Lookup.Unreadable("busy")
        assertEquals(10_100, app.uid())
    }

    @Test
    fun anotherInstallationIsNotServed() {
        lookup = PackagesList.Lookup.Found(10_100)
        assertEquals(10_100, app.uid())
        lookup = PackagesList.Lookup.Found(10_200)
        assertEquals(null, app.uid())
        // Nor once Android gives the first ID to it again.
        lookup = PackagesList.Lookup.Found(10_100)
        assertEquals(null, app.uid())
    }

    @Test
    fun onlyTheAppItselfIsServed() {
        assertTrue(app.serves(10_100))
        listOf(10_101, SHELL, ROOT, PER_USER + 10_100).forEach { assertFalse(app.serves(it), "UID $it") }
        lookup = PackagesList.Lookup.NotInstalled
        assertFalse(app.serves(10_100))
    }

    @Test
    fun aStrangerIsRefusedWithoutALook() {
        var looks = 0
        val counted =
            AppPresence(10_100) {
                looks++
                lookup
            }
        assertFalse(counted.serves(10_101))
        assertEquals(0, looks)
        assertTrue(counted.serves(10_100))
        assertEquals(1, looks)
    }

    @Test
    fun anotherInstallationWithANewUidIsNotServed() {
        lookup = PackagesList.Lookup.Found(10_200)
        assertFalse(app.serves(10_200))
        assertFalse(app.serves(10_100))
    }

    private companion object {
        const val SHELL = 2_000
        const val ROOT = 0

        /** The same app in another user is another UID. */
        const val PER_USER = 100_000
    }
}
