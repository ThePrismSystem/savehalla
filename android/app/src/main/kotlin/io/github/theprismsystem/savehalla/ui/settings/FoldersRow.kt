package io.github.theprismsystem.savehalla.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The game folders the player chose and the ones the emulators' settings name. */
@Composable
internal fun FoldersRow(
    folders: List<String>,
    emulatorFolders: List<Pair<String, String>>,
    folderError: Boolean,
    unreadable: Set<String>,
    actions: SettingsActions,
) {
    Column(Modifier.fillMaxWidth().bottomDivider().padding(vertical = 8.dp)) {
        Text(
            stringResource(R.string.settings_game_folders),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Normal,
            color = Tokens.Text,
        )
        folders.forEach { folder ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    folder,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tokens.TextSecondary,
                )
                IconButton({ actions.onRemoveFolder(folder) }) {
                    Icon(
                        painterResource(R.drawable.ic_close),
                        stringResource(R.string.action_remove_folder, folder),
                        tint = Tokens.TextSecondary,
                    )
                }
            }
            if (folder in unreadable) UnreadableNote()
        }
        FolderActions(actions)
        if (folderError) {
            Text(
                stringResource(R.string.err_folder_location),
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.Error,
            )
        }
        if (emulatorFolders.isNotEmpty()) {
            Text(
                stringResource(R.string.settings_folders_emulators),
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.Text,
            )
            emulatorFolders.forEach { (folder, emulator) ->
                Text(
                    stringResource(R.string.settings_folders_from_emulator, folder, emulator),
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tokens.TextSecondary,
                )
                if (folder in unreadable) UnreadableNote()
            }
        }
    }
}

@Composable
private fun UnreadableNote() {
    Text(
        stringResource(R.string.settings_folder_unreadable),
        style = MaterialTheme.typography.bodySmall,
        color = Tokens.NeedsAnswer,
    )
}

@Composable
private fun FolderActions(actions: SettingsActions) {
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(actions.onAddFolder, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.action_add_folder), color = Tokens.LinkPressed)
        }
        OutlinedButton(actions.onLookAgain, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.action_look_again), color = Tokens.LinkPressed)
        }
    }
    Text(
        stringResource(R.string.settings_look_again_help),
        Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = Tokens.TextSecondary,
    )
}
