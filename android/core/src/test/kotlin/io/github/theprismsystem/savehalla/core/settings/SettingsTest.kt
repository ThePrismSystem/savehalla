package io.github.theprismsystem.savehalla.core.settings

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.definitions.installed
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsTest {
    private val ready =
        Settings(
            serverUrl = "https://romm.example",
            deviceId = "dev",
            backupStarted = true,
            watched = setOf("org.dolphinemu.dolphinemu"),
        )

    @Test
    fun alphaOneSignInBecomesAnAccount() {
        val alphaOne = Settings(serverUrl = "https://romm.example", deviceId = "dev-1", scopes = setOf("me.read"))
        assertEquals(Account.SignedIn("https://romm.example", "dev-1", setOf("me.read")), alphaOne.account)
        assertEquals<Account?>(alphaOne.account, alphaOne.signedIn)
        assertEquals(Account.TokenRefused("https://romm.example", "dev-1"), alphaOne.copy(signedOut = true).account)
        assertNull(alphaOne.copy(signedOut = true).signedIn)
        // Signing out keeps the server, so signing in again can tell whether it's another one.
        assertEquals(Account.SignedOut("https://romm.example"), alphaOne.copy(deviceId = null).account)
        assertEquals(Account.SignedOut(null), Settings(deviceId = "dev-1").account)
    }

    @Test
    fun anotherAddressOrDeviceIdIsAnotherLibrary() {
        assertFalse(Settings().isAnotherLibrary("https://romm.example", "dev"))
        assertFalse(ready.isAnotherLibrary("https://romm.example/", "dev"))
        assertTrue(ready.isAnotherLibrary("https://other.example", "dev"))
        assertTrue(ready.isAnotherLibrary("https://romm.example", "dev-2"))
        val signedOut = ready.copy(deviceId = null, lastDeviceId = "dev")
        assertFalse(signedOut.isAnotherLibrary("https://romm.example", "dev"))
        assertTrue(signedOut.isAnotherLibrary("https://romm.example", "dev-2"))
        // Settings from before the last ID was kept.
        assertFalse(ready.copy(deviceId = null).isAnotherLibrary("https://romm.example", "dev-2"))
    }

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
    fun uploadSlotIncludesTheDeviceId() {
        // Two Thors share a name. Each backs up to its own slot, so RomM's cleanup keeps both.
        assertEquals("Thor (01234567)", ready.copy(deviceName = "Thor").uploadSlot("0123456789abcdef"))
        assertEquals("Thor (fedcba98)", ready.copy(deviceName = "Thor").uploadSlot("fedcba9876543210"))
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
    fun anAppThatIsNoEmulatorAnyMoreIsNeitherWatchedNorHeld() {
        val game = "com.miHoYo.Yuanshen"
        val eden = "dev.eden.eden_emulator"
        val settings = ready.copy(watched = setOf(game, eden), mode = SyncMode.TWO_WAY)
        val all = DefinitionLoader.loadAll()
        assertEquals(listOf(eden), settings.watchRequest(1, all.installed { "Genshin Impact" }).hold)
        assertEquals(listOf(eden), settings.watchRequest(1, all.installed { "Genshin Impact" }).packages)
        assertEquals(listOf(game, eden), settings.watchRequest(1, all.installed { "Eden Optimized" }).hold)
    }

    @Test
    fun holdsTheWatchedEmulatorsOnlyInTwoWaySync() {
        val settings =
            Settings(
                watched = setOf("b.emu", "a.emu"),
                backupStarted = true,
                serverUrl = "https://romm.example",
                deviceId = "dev-1",
            )
        assertEquals(emptyList(), settings.holds)
        assertEquals(listOf("a.emu", "b.emu"), settings.copy(mode = SyncMode.TWO_WAY).holds)
        assertEquals(emptyList(), settings.copy(mode = SyncMode.TWO_WAY, backupStarted = false).holds)
    }

    @Test
    fun aSignInEndsSoonInItsLastWeek() {
        val day = 24L * 60 * 60 * 1000
        val settings = Settings(serverUrl = "https://romm.example", deviceId = "d", signInEndsAtMs = 30 * day)
        assertEquals(false, settings.signInEndsSoon(20 * day))
        assertEquals(true, settings.signInEndsSoon(24 * day))
        assertEquals(false, settings.copy(signInEndsAtMs = null).signInEndsSoon(24 * day))
        assertEquals(false, settings.copy(signedOut = true).signInEndsSoon(24 * day))
    }
}
