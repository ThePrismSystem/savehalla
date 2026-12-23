package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsScreen
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsUiState

/** The Emulators screen's list, under a line saying what turning one on does. */
@Composable
internal fun EmulatorsStep(
    emulators: EmulatorsUiState?,
    actions: EmulatorsActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Body(stringResource(R.string.setup_emulators_body))
        emulators?.let { EmulatorsScreen(it, actions) }
    }
}
