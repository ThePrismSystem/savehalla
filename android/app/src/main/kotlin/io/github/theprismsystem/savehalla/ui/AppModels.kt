package io.github.theprismsystem.savehalla.ui

import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.conflict.ConflictViewModel
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichGameViewModel
import io.github.theprismsystem.savehalla.ui.settings.SettingsViewModel
import io.github.theprismsystem.savehalla.ui.settings.UploadGamesViewModel
import io.github.theprismsystem.savehalla.ui.setup.SetupViewModel
import io.github.theprismsystem.savehalla.ui.status.StatusViewModel
import io.github.theprismsystem.savehalla.ui.status.hasOlderSaves
import io.github.theprismsystem.savehalla.ui.versions.VersionsViewModel

/** The view model of each screen. */
class AppModels(
    val status: StatusViewModel,
    val emulators: EmulatorsViewModel,
    val settings: SettingsViewModel,
    val asks: Asks,
    val setup: SetupViewModel,
)

/**
 * What opens over the app: "Which game is this?", "Both saves changed", a game's older saves, and the
 * sign-in that lets SaveHalla upload games.
 */
class Asks(
    val which: WhichGameViewModel,
    val conflict: ConflictViewModel,
    val versions: VersionsViewModel,
    val uploads: UploadGamesViewModel,
) {
    /** Opens the question [row] asks, or else the older saves of its game. */
    fun open(row: StatusRow) {
        when (row.kind) {
            RowKind.WHICH_GAME -> which.open(row.path)
            RowKind.CONFLICT -> row.conflict?.let(conflict::open)
            else -> openOlder(row)
        }
    }

    fun openOlder(row: StatusRow) {
        if (hasOlderSaves(row)) versions.open(row.path, row.pkg)
    }
}
