package io.github.theprismsystem.savehalla.ui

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
    val which: WhichGameViewModel,
    val setup: SetupViewModel,
)
