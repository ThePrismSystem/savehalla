package io.github.theprismsystem.savehalla.core.setup

import io.github.theprismsystem.savehalla.core.settings.Settings

/** The steps of first setup, in order. */
enum class SetupStep { DATA, SIGN_IN, HELPER, GAMES, EMULATORS, START, FIRST_SYNC, DONE }

/** Which setup step comes next. */
object SetupState {
    /** The first step not yet satisfied. [SetupStep.DONE] once backups have started and the device is signed in. */
    fun next(
        settings: Settings,
        signedIn: Boolean,
        helperRunning: Boolean,
        filesAccess: Boolean,
        dataChosen: Boolean,
    ): SetupStep =
        when {
            !dataChosen -> SetupStep.DATA
            !signedIn -> SetupStep.SIGN_IN
            settings.backupStarted -> SetupStep.DONE
            !helperRunning -> SetupStep.HELPER
            !filesAccess || settings.gameFolders.isEmpty() -> SetupStep.GAMES
            settings.watched.isEmpty() -> SetupStep.EMULATORS
            else -> SetupStep.START
        }

    /**
     * The step on screen, given the [next] unfinished one and the furthest the player has
     * [reached]. Sign-in and the helper move on by themselves once done. The games and emulators
     * steps wait for Continue, so the player can add more than one folder or emulator. The first sync shows
     * only right after Start, as it goes on without the screen.
     */
    fun shown(
        next: SetupStep,
        reached: SetupStep,
    ): SetupStep =
        when {
            next == SetupStep.DONE -> if (reached == SetupStep.FIRST_SYNC) reached else next
            next <= SetupStep.HELPER -> next
            else -> minOf(next, maxOf(reached, SetupStep.GAMES))
        }
}
