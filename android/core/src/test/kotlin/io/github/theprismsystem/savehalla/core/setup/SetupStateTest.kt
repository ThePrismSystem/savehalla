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
        dataChosen: Boolean = true,
    ) = SetupState.next(settings, signedIn, helperRunning, filesAccess, dataChosen)

    @Test
    fun whereTheDataGoesComesFirst() {
        assertEquals(SetupStep.DATA, next(Settings(), signedIn = false, dataChosen = false))
        assertEquals(SetupStep.DATA, SetupState.shown(SetupStep.DATA, SetupStep.DATA))
    }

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
    fun theFirstSyncShowsOnlyRightAfterStart() {
        assertEquals(SetupStep.FIRST_SYNC, SetupState.shown(SetupStep.DONE, SetupStep.FIRST_SYNC))
        assertEquals(SetupStep.DONE, SetupState.shown(SetupStep.DONE, SetupStep.DONE))
        assertEquals(SetupStep.SIGN_IN, SetupState.shown(SetupStep.SIGN_IN, SetupStep.FIRST_SYNC))
    }

    @Test
    fun signedOutReturnsToSignIn() {
        assertEquals(SetupStep.SIGN_IN, next(ready.copy(backupStarted = true), signedIn = false))
    }

    @Test
    fun signInAndHelperMoveOnByThemselves() {
        assertEquals(SetupStep.GAMES, SetupState.shown(next = SetupStep.GAMES, reached = SetupStep.HELPER))
        assertEquals(SetupStep.GAMES, SetupState.shown(next = SetupStep.START, reached = SetupStep.SIGN_IN))
    }

    @Test
    fun gamesAndEmulatorsWaitForContinue() {
        assertEquals(SetupStep.GAMES, SetupState.shown(next = SetupStep.START, reached = SetupStep.GAMES))
        assertEquals(SetupStep.EMULATORS, SetupState.shown(next = SetupStep.START, reached = SetupStep.EMULATORS))
    }

    @Test
    fun anUnfinishedStepComesBack() {
        assertEquals(SetupStep.HELPER, SetupState.shown(next = SetupStep.HELPER, reached = SetupStep.START))
        assertEquals(SetupStep.SIGN_IN, SetupState.shown(next = SetupStep.SIGN_IN, reached = SetupStep.DONE))
    }

    @Test
    fun startedBackupsSkipTheRest() {
        assertEquals(SetupStep.DONE, SetupState.shown(next = SetupStep.DONE, reached = SetupStep.SIGN_IN))
    }
}
