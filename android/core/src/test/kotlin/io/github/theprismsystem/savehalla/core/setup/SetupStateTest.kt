package io.github.theprismsystem.savehalla.core.setup

import io.github.theprismsystem.savehalla.core.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals

class SetupStateTest {
    private val ready =
        Settings(
            serverUrl = "https://romm.example",
            deviceId = "d1",
            gameFolders = listOf("/storage/emulated/0/ROMs"),
            watched = setOf("org.dolphinemu.dolphinemu"),
        )

    private fun next(
        settings: Settings = ready,
        signedIn: Boolean = true,
        helperRunning: Boolean = true,
        filesAccess: Boolean = true,
    ) = SetupState.next(settings, signedIn, helperRunning, filesAccess)

    @Test
    fun startsAtSignIn() {
        assertEquals(SetupStep.SIGN_IN, next(Settings(), signedIn = false, helperRunning = false, filesAccess = false))
    }

    @Test
    fun helperAfterSignIn() {
        assertEquals(SetupStep.HELPER, next(helperRunning = false, filesAccess = false))
    }

    @Test
    fun gamesNeedsAccessAndAFolder() {
        assertEquals(SetupStep.GAMES, next(filesAccess = false))
        assertEquals(SetupStep.GAMES, next(ready.copy(gameFolders = emptyList())))
    }

    @Test
    fun emulatorsNeedsOneWatched() {
        assertEquals(SetupStep.EMULATORS, next(ready.copy(watched = emptySet())))
    }

    @Test
    fun startLast() {
        assertEquals(SetupStep.START, next())
    }

    @Test
    fun doneAfterStart() {
        assertEquals(SetupStep.DONE, next(ready.copy(backupStarted = true), helperRunning = false, filesAccess = false))
    }

    @Test
    fun signedOutReturnsToSignIn() {
        assertEquals(SetupStep.SIGN_IN, next(ready.copy(backupStarted = true), signedIn = false))
    }
}
