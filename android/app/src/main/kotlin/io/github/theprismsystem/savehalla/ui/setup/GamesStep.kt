package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.FolderRow
import io.github.theprismsystem.savehalla.ui.shell.PrimaryButton
import io.github.theprismsystem.savehalla.ui.shell.SecondaryButton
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
        FolderRow(folder, actions.onRemoveFolder, MaterialTheme.typography.bodyMedium, Tokens.Text)
    }
    SecondaryButton(stringResource(R.string.action_add_folder), actions.onAddFolder)
    if (games.folderError) Problem(stringResource(R.string.err_folder_location))
}
