package io.github.theprismsystem.savehalla.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.FolderRow
import io.github.theprismsystem.savehalla.ui.shell.SecondaryButton
import io.github.theprismsystem.savehalla.ui.shell.Small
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
            FolderRow(folder, actions.onRemoveFolder, MaterialTheme.typography.bodySmall, Tokens.TextSecondary)
            if (folder in unreadable) UnreadableNote()
        }
        FolderActions(actions)
        if (folderError) {
            Small(
                stringResource(R.string.err_folder_location),
                color = Tokens.Error,
                modifier = Modifier.padding(top = 6.dp),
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
                Small(
                    stringResource(R.string.settings_folders_from_emulator, folder, emulator),
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (folder in unreadable) UnreadableNote()
            }
        }
    }
}

@Composable
private fun UnreadableNote() {
    Small(stringResource(R.string.settings_folder_unreadable), color = Tokens.NeedsAnswer)
}

@Composable
private fun FolderActions(actions: SettingsActions) {
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryButton(stringResource(R.string.action_add_folder), actions.onAddFolder)
        SecondaryButton(stringResource(R.string.action_look_again), actions.onLookAgain)
    }
    Small(
        stringResource(R.string.settings_look_again_help),
        modifier = Modifier.padding(top = 6.dp),
    )
}
