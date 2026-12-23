package io.github.theprismsystem.savehalla.core.setup

import io.github.theprismsystem.savehalla.core.settings.Settings

/** The steps of first setup, in order. */
enum class SetupStep { SIGN_IN, HELPER, GAMES, EMULATORS, START, DONE }

/** Which setup step comes next. */
object SetupState {
    /** The first step not yet satisfied; [SetupStep.DONE] once backups have started and the device is signed in. */
    fun next(
        settings: Settings,
        signedIn: Boolean,
        helperRunning: Boolean,
        filesAccess: Boolean,
    ): SetupStep =
        when {
            !signedIn -> SetupStep.SIGN_IN
            settings.backupStarted -> SetupStep.DONE
            !helperRunning -> SetupStep.HELPER
            !filesAccess || settings.gameFolders.isEmpty() -> SetupStep.GAMES
            settings.watched.isEmpty() -> SetupStep.EMULATORS
            else -> SetupStep.START
        }
}
