package io.github.theprismsystem.savehalla.ui

import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.conflict.ConflictViewModel
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichCoreViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichGameViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichSaveViewModel
import io.github.theprismsystem.savehalla.ui.settings.SettingsViewModel
import io.github.theprismsystem.savehalla.ui.settings.UploadGamesViewModel
import io.github.theprismsystem.savehalla.ui.setup.SetupViewModel
import io.github.theprismsystem.savehalla.ui.share.WhichSavesViewModel
import io.github.theprismsystem.savehalla.ui.status.PanelPage
import io.github.theprismsystem.savehalla.ui.status.PanelState
import io.github.theprismsystem.savehalla.ui.status.StatusViewModel
import io.github.theprismsystem.savehalla.ui.status.hasOlderSaves
import io.github.theprismsystem.savehalla.ui.update.UpdateViewModel
import io.github.theprismsystem.savehalla.ui.versions.VersionsViewModel

/** The view model of each screen. */
class AppModels(
    val status: StatusViewModel,
    val emulators: EmulatorsViewModel,
    val settings: SettingsViewModel,
    val asks: Asks,
    val setup: SetupViewModel,
    val update: UpdateViewModel,
)

/**
 * What SaveHalla can't tell by itself: which game a file is, which core plays it, which game a save is
 * from, and which of several saves to keep.
 */
class Questions(
    val which: WhichGameViewModel,
    val core: WhichCoreViewModel,
    val save: WhichSaveViewModel,
    val saves: WhichSavesViewModel,
)

/**
 * What opens over the app: the [questions], "Both saves changed", and the sign-in that lets SaveHalla upload
 * games. A game's older saves open in its [panel].
 */
class Asks(
    val questions: Questions,
    val conflict: ConflictViewModel,
    val versions: VersionsViewModel,
    val uploads: UploadGamesViewModel,
    private val panel: PanelState,
) {
    /** Opens the question [row] asks, or else the older saves of its game. */
    fun open(row: StatusRow) {
        when (row.kind) {
            RowKind.WHICH_GAME -> questions.which.open(row.path)
            RowKind.WHICH_CORE -> questions.core.open(row)
            RowKind.WHICH_SAVE -> questions.save.open(row)
            RowKind.WHICH_SAVES -> questions.saves.open()
            RowKind.CONFLICT -> row.conflict?.let(conflict::open)
            else -> openOlder(row)
        }
    }

    fun openOlder(row: StatusRow) {
        if (!hasOlderSaves(row)) return
        versions.open(row.path, row.pkg)
        panel.show(row, PanelPage.OLDER)
    }
}
