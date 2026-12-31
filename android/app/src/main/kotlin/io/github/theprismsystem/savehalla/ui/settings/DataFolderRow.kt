package io.github.theprismsystem.savehalla.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.setup.DataActions
import io.github.theprismsystem.savehalla.ui.setup.DataProblem
import io.github.theprismsystem.savehalla.ui.setup.DataUi
import io.github.theprismsystem.savehalla.ui.shell.EvenSegments
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Where SaveHalla keeps its settings and save backups. */
@Composable
internal fun DataFolderRow(
    data: DataUi,
    actions: DataActions,
) {
    Column(
        Modifier.fillMaxWidth().bottomDivider().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(R.string.settings_data),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Normal,
            color = Tokens.Text,
        )
        Text(
            data.folder?.let { stringResource(R.string.settings_data_folder, it) }
                ?: stringResource(R.string.settings_data_private),
            style = MaterialTheme.typography.bodySmall,
            color = Tokens.TextSecondary,
        )
        DataProblem(data)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val choose = if (data.filesAccess) actions.onChoose else actions.onAllowFiles
            val label = if (data.filesAccess) R.string.action_choose_folder else R.string.action_allow_files
            Choice(label, data.working, choose)
            if (data.folder != null) Choice(R.string.action_keep_private, data.working, actions.onKeepPrivate)
        }
    }
}

@Composable
private fun Choice(
    label: Int,
    working: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick, enabled = !working, border = BorderStroke(1.dp, Tokens.Primary)) {
        Text(stringResource(label), color = Tokens.LinkPressed)
    }
}

/** How long save backups stay. */
@Composable
internal fun KeepBackupsRow(
    forGood: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val labels = listOf(stringResource(R.string.settings_backups_30), stringResource(R.string.settings_backups_forever))
    val help = if (forGood) R.string.settings_backups_forever_help else R.string.settings_backups_30_help
    SettingRow(stringResource(R.string.settings_backups), stringResource(help)) {
        EvenSegments(labels, if (forGood) 1 else 0) { onChange(it == 1) }
    }
}
