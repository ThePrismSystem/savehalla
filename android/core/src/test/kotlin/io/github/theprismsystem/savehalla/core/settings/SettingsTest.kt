package io.github.theprismsystem.savehalla.core.settings

import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsTest {
    private val ready = Settings(deviceId = "dev", backupStarted = true, watched = setOf("org.dolphinemu.dolphinemu"))

    @Test
    fun alphaOneSettingsLoad() {
        // settings.json as 0.1.0-alpha.1 wrote it, every field present.
        val alphaOne =
            """
            {"serverUrl":"https://romm.example","deviceName":"Thor","deviceId":"dev-1","installId":"install-1",
            "signedOut":false,"backupStarted":true,"notification":"WHEN_NEEDED","keepVersions":20,
            "startAtBoot":false,"starter":"script","gameFolders":["/storage/games"],
            "emulatorFolders":{"org.dolphinemu.dolphinemu":["/storage/gc"]},"watched":["org.dolphinemu.dolphinemu"],
            "profiles":{"org.ppsspp.ppsspp":"2"},"mode":"TWO_WAY","uploadGames":true,
            "scopes":["me.read","assets.write"]}
            """.trimIndent()
        val file = Files.createTempFile("settings", ".json").toFile().apply { writeText(alphaOne) }
        try {
            val read = JsonFileStore(file, Settings.serializer()) { Settings() }.read()
            assertEquals(
                Settings(
                    serverUrl = "https://romm.example",
                    deviceName = "Thor",
                    deviceId = "dev-1",
                    installId = "install-1",
                    backupStarted = true,
                    notification = NotificationMode.WHEN_NEEDED,
                    keepVersions = 20,
                    startAtBoot = false,
                    starter = "script",
                    gameFolders = listOf("/storage/games"),
                    emulatorFolders = mapOf("org.dolphinemu.dolphinemu" to listOf("/storage/gc")),
                    watched = setOf("org.dolphinemu.dolphinemu"),
                    profiles = mapOf("org.ppsspp.ppsspp" to "2"),
                    mode = SyncMode.TWO_WAY,
                    uploadGames = true,
                    scopes = setOf("me.read", "assets.write"),
                ),
                read,
            )
        } finally {
            file.delete()
        }
    }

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
