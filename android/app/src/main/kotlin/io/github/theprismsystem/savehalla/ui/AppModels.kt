package io.github.theprismsystem.savehalla.ui

import io.github.theprismsystem.savehalla.ui.conflict.ConflictViewModel
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsViewModel
import io.github.theprismsystem.savehalla.ui.games.GamesViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichGameViewModel
import io.github.theprismsystem.savehalla.ui.settings.SettingsViewModel
import io.github.theprismsystem.savehalla.ui.setup.SetupViewModel
import io.github.theprismsystem.savehalla.ui.status.StatusViewModel

/** The view model of each screen. */
class AppModels(
    val status: StatusViewModel,
    val games: GamesViewModel,
    val emulators: EmulatorsViewModel,
    val settings: SettingsViewModel,
    val asks: Asks,
    val setup: SetupViewModel,
)

/** The questions shown over the app: "Which game is this?" and "Both saves changed". */
class Asks(
    val which: WhichGameViewModel,
    val conflict: ConflictViewModel,
)
