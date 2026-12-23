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
}
