package io.github.theprismsystem.savehalla.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.ui.shell.EvenSegments
import io.github.theprismsystem.savehalla.ui.shell.ModeChoice
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.shell.modeDetail
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** What the helper card shows; [starter] and [startedAtMs] come from the running helper's greeting. */
data class HelperCardState(
    val running: Boolean,
    val starter: String?,
    val startedAtMs: Long?,
)

data class SettingsUiState(
    val settings: Settings,
    /** The RomM server's host while signed in. */
    val server: String?,
    val helper: HelperCardState,
    val uploadsToday: Int,
    val lastCheckMs: Long?,
    val nowMs: Long,
    /** The last folder picked was somewhere SaveHalla can't read. */
    val folderError: Boolean = false,
    /** Folders the emulators' own settings name, with the emulator's name. */
    val emulatorFolders: List<Pair<String, String>> = emptyList(),
    val uploads: UploadGamesUi = UploadGamesUi(),
)

data class SettingsActions(
    val onNotification: (NotificationMode) -> Unit = {},
    val onKeepVersions: (Int?) -> Unit = {},
    val onStartAtBoot: (Boolean) -> Unit = {},
    val onAddFolder: () -> Unit = {},
    val onRemoveFolder: (String) -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onRestartHelper: () -> Unit = {},
    val onMode: (SyncMode) -> Unit = {},
    val onUploadGames: (Boolean) -> Unit = {},
)

const val KOFI_URL = "https://ko-fi.com/theprismsystem"
private const val WIDE_DP = 760

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().padding(top = 8.dp)) {
        if (maxWidth >= WIDE_DP.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                LazyColumn(Modifier.width(540.dp)) { rows(state, actions, helper = false) }
                HelperCard(state, actions.onRestartHelper, Modifier.weight(1f))
            }
        } else {
            LazyColumn { rows(state, actions, helper = true) }
        }
    }
}

private fun LazyListScope.rows(
    state: SettingsUiState,
    actions: SettingsActions,
    helper: Boolean,
) {
    item { ModeRow(state.settings.mode, actions.onMode) }
    item { NotificationRow(state.settings.notification, actions.onNotification) }
    item { VersionsRow(state.settings.keepVersions, actions.onKeepVersions) }
    item { StartAtBootRow(state.settings.startAtBoot, actions.onStartAtBoot) }
    item { FoldersRow(state.settings.gameFolders, state.emulatorFolders, state.folderError, actions) }
    item { UploadGamesRow(state.uploads, actions.onUploadGames) }
    state.server?.let { server -> item { AccountRow(server, actions.onSignOut) } }
    if (helper) item { HelperCard(state, actions.onRestartHelper, Modifier.padding(vertical = 12.dp)) }
    item { KofiRow() }
}

/** A setting's name and help, with its control beside it, or under it on a narrow screen. */
@Composable
internal fun SettingRow(
    title: String,
    help: String?,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .bottomDivider()
            .padding(vertical = 8.dp),
    ) {
        val texts = @Composable { textModifier: Modifier ->
            Column(textModifier) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Normal,
                    color = Tokens.Text,
                )
                help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Tokens.TextSecondary) }
            }
        }
        if (maxWidth < STACK_DP.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                texts(Modifier)
                Row(content = trailing)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                texts(Modifier.weight(1f))
                trailing()
            }
        }
    }
}

private const val STACK_DP = 480

@Composable
private fun ModeRow(
    mode: SyncMode,
    onChange: (SyncMode) -> Unit,
) {
    SettingRow(stringResource(R.string.settings_mode), stringResource(modeDetail(mode))) {
        ModeChoice(mode, onChange)
    }
}

@Composable
private fun NotificationRow(
    mode: NotificationMode,
    onChange: (NotificationMode) -> Unit,
) {
    val help =
        when (mode) {
            NotificationMode.ALWAYS -> R.string.settings_notification_always_help
            NotificationMode.WHEN_NEEDED -> R.string.settings_notification_when_needed_help
        }
    val options = listOf(NotificationMode.ALWAYS, NotificationMode.WHEN_NEEDED)
    val labels =
        listOf(
            stringResource(R.string.settings_notification_always),
            stringResource(R.string.settings_notification_when_needed),
        )
    SettingRow(stringResource(R.string.settings_notification), stringResource(help)) {
        EvenSegments(labels, options.indexOf(mode)) { onChange(options[it]) }
    }
}

@Composable
private fun VersionsRow(
    keep: Int?,
    onChange: (Int?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val help =
        keep?.let { pluralStringResource(R.plurals.settings_versions_help, it, it) }
            ?: stringResource(R.string.settings_versions_off_help)
    SettingRow(stringResource(R.string.settings_versions), help) {
        OutlinedButton({
            open = true
        }, border = BorderStroke(1.dp, Tokens.Outline)) { Text(versionsLabel(keep), color = Tokens.Text) }
        DropdownMenu(open, { open = false }, containerColor = Tokens.SurfaceHigh) {
            Settings.KEEP_CHOICES.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(versionsLabel(choice)) },
                    onClick = {
                        open = false
                        onChange(choice)
                    },
                )
            }
        }
    }
}

@Composable
private fun versionsLabel(keep: Int?) =
    keep?.let { stringResource(R.string.settings_versions_last, it) } ?: stringResource(R.string.settings_versions_off)

@Composable
private fun StartAtBootRow(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    SettingRow(
        stringResource(R.string.settings_start_at_boot),
        stringResource(R.string.settings_start_at_boot_help),
        Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange),
    ) {
        Switch(
            on,
            null,
            colors = SwitchDefaults.colors(checkedTrackColor = Tokens.Primary, checkedThumbColor = Tokens.Ground),
        )
    }
}

@Composable
private fun FoldersRow(
    folders: List<String>,
    emulatorFolders: List<Pair<String, String>>,
    folderError: Boolean,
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
        }
        OutlinedButton(actions.onAddFolder, Modifier.padding(top = 6.dp), border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.action_add_folder), color = Tokens.LinkPressed)
        }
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
            }
        }
    }
}

@Composable
private fun AccountRow(
    server: String,
    onSignOut: () -> Unit,
) {
    var asking by remember { mutableStateOf(false) }
    SettingRow(stringResource(R.string.settings_account), stringResource(R.string.settings_signed_in, server)) {
        OutlinedButton({ asking = true }, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.action_sign_out), color = Tokens.LinkPressed)
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.sign_out_title)) },
            text = { Text(stringResource(R.string.sign_out_body)) },
            confirmButton = {
                TextButton({
                    asking = false
                    onSignOut()
                }) { Text(stringResource(R.string.action_sign_out)) }
            },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.action_cancel)) } },
            containerColor = Tokens.SurfaceHigh,
        )
    }
}
