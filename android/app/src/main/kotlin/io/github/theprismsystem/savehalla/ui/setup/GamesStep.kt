package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Files access first, then the folders the games are in. */
@Composable
internal fun ColumnScope.GamesStep(
    games: GamesUi,
    actions: SetupActions,
) {
    Body(stringResource(R.string.setup_games_access))
    if (!games.filesAccess) PrimaryButton(stringResource(R.string.action_allow_files), actions.onAllowFiles)
    Body(stringResource(R.string.setup_games_folders))
    games.folders.forEach { folder ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(folder, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Tokens.Text)
            IconButton({ actions.onRemoveFolder(folder) }) {
                Icon(
                    painterResource(R.drawable.ic_close),
                    stringResource(R.string.action_remove_folder, folder),
                    tint = Tokens.TextSecondary,
                )
            }
        }
    }
    OutlinedButton(actions.onAddFolder, border = BorderStroke(1.dp, Tokens.Primary)) {
        Text(stringResource(R.string.action_add_folder), color = Tokens.LinkPressed)
    }
    if (games.folderError) Problem(stringResource(R.string.err_folder_location))
}
