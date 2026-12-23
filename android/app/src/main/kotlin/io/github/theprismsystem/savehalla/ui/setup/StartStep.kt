package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.ui.shell.ModeChoice
import io.github.theprismsystem.savehalla.ui.shell.modeDetail
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The last step: how to sync, then the button at the bottom of the page. */
@Composable
internal fun ColumnScope.StartStep(
    mode: SyncMode,
    onMode: (SyncMode) -> Unit,
) {
    Body(stringResource(R.string.setup_start_body))
    Text(
        stringResource(R.string.setup_mode_title),
        Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = Tokens.Text,
    )
    ModeChoice(mode, onMode)
    Body(stringResource(modeDetail(mode)))
}
