package io.github.theprismsystem.savehalla.ui

import io.github.theprismsystem.savehalla.ui.conflict.ConflictViewModel
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsViewModel
import io.github.theprismsystem.savehalla.ui.games.GamesViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichGameViewModel
import io.github.theprismsystem.savehalla.ui.settings.SettingsViewModel
import io.github.theprismsystem.savehalla.ui.settings.UploadGamesViewModel
import io.github.theprismsystem.savehalla.ui.setup.SetupViewModel
import io.github.theprismsystem.savehalla.ui.status.StatusViewModel
import io.github.theprismsystem.savehalla.ui.versions.VersionsViewModel

/** The view model of each screen. */
class AppModels(
    val status: StatusViewModel,
    val games: GamesViewModel,
    val emulators: EmulatorsViewModel,
    val settings: SettingsViewModel,
    val asks: Asks,
    val setup: SetupViewModel,
)

/**
 * What opens over the app: "Which game is this?", "Both saves changed", a game's versions, and the
 * sign-in that lets SaveHalla upload games.
 */
class Asks(
    val which: WhichGameViewModel,
    val conflict: ConflictViewModel,
    val versions: VersionsViewModel,
    val uploads: UploadGamesViewModel,
)
