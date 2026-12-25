package io.github.theprismsystem.savehalla.core.helper

import kotlin.test.Test
import kotlin.test.assertEquals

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
        lookup = PackagesList.Lookup.Found(10_200)
        assertEquals(10_200, app.uid())
    }
}
