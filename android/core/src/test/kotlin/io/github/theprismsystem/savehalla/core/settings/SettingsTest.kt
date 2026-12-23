package io.github.theprismsystem.savehalla.core.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsTest {
    private val ready = Settings(deviceId = "dev", backupStarted = true, watched = setOf("org.dolphinemu.dolphinemu"))

    @Test
    fun backsUpAWatchedEmulatorOnceStarted() {
        assertEquals(true, ready.backsUp("org.dolphinemu.dolphinemu"))
    }

    @Test
    fun doesNotBackUpOtherwise() {
        assertEquals(false, ready.backsUp("dev.eden.eden_emulator"))
        assertEquals(false, ready.copy(backupStarted = false).backsUp("org.dolphinemu.dolphinemu"))
        assertEquals(false, ready.copy(deviceId = null).backsUp("org.dolphinemu.dolphinemu"))
        assertEquals(false, ready.copy(signedOut = true).backsUp("org.dolphinemu.dolphinemu"))
    }

    @Test
    fun backupOnlyUploadsToTheDeviceSlot() {
        assertEquals("Thor", ready.copy(deviceName = "Thor").uploadSlot("dev"))
        assertEquals("dev", ready.uploadSlot("dev"))
    }

    @Test
    fun twoWayUploadsToAutosave() {
        assertEquals("autosave", ready.copy(deviceName = "Thor", mode = SyncMode.TWO_WAY).uploadSlot("dev"))
    }

    @Test
    fun pullsOnlyInTwoWayForWatchedEmulators() {
        val twoWay = ready.copy(mode = SyncMode.TWO_WAY)
        assertEquals(false, ready.pullsFor("org.dolphinemu.dolphinemu"))
        assertEquals(true, twoWay.pullsFor("org.dolphinemu.dolphinemu"))
        assertEquals(false, twoWay.pullsFor("dev.eden.eden_emulator"))
        assertEquals(false, twoWay.copy(signedOut = true).pullsFor("org.dolphinemu.dolphinemu"))
    }

    @Test
    fun holdsTheWatchedEmulatorsOnlyInTwoWaySync() {
        val settings = Settings(watched = setOf("b.emu", "a.emu"), backupStarted = true, deviceId = "dev-1")
        assertEquals(emptyList(), settings.holds)
        assertEquals(listOf("a.emu", "b.emu"), settings.copy(mode = SyncMode.TWO_WAY).holds)
        assertEquals(emptyList(), settings.copy(mode = SyncMode.TWO_WAY, backupStarted = false).holds)
    }
}
