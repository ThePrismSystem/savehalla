package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.data.FoundData
import io.github.theprismsystem.savehalla.ui.shell.PrimaryButton
import io.github.theprismsystem.savehalla.ui.shell.Small
import io.github.theprismsystem.savehalla.ui.status.textOf
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The first step: where SaveHalla's settings and save backups go, or what to do with those already there. */
@Composable
internal fun ColumnScope.DataStep(
    data: DataUi,
    actions: DataActions,
) {
    val found = data.found
    if (found != null) {
        Found(found, data.working, actions)
    } else {
        Body(stringResource(R.string.setup_data_private))
        Body(stringResource(R.string.setup_data_folder))
        if (!data.filesAccess) Body(stringResource(R.string.setup_data_access))
        Buttons {
            PrimaryButton(stringResource(R.string.action_keep_private), actions.onKeepPrivate, enabled = !data.working)
            if (data.filesAccess) {
                Secondary(R.string.action_choose_folder, data.working, actions.onChoose)
            } else {
                Secondary(R.string.action_allow_files, data.working, actions.onAllowFiles)
            }
        }
    }
    DataProblem(data)
}

@Composable
private fun ColumnScope.Found(
    found: FoundData,
    working: Boolean,
    actions: DataActions,
) {
    val backups = pluralStringResource(R.plurals.setup_data_backups, found.backups, found.backups)
    val server = found.server
    Body(stringResource(R.string.setup_data_found, found.folder.path, backups))
    if (server != null) Body(stringResource(R.string.setup_data_restore, server))
    Body(stringResource(R.string.setup_data_fresh))
    Buttons {
        if (server != null) {
            PrimaryButton(stringResource(R.string.action_restore_settings), actions.onRestore, enabled = !working)
        }
        Secondary(R.string.action_start_fresh, working, actions.onStartFresh)
        Secondary(R.string.action_choose_another, working, actions.onPickAnother)
    }
}

/** What is wrong with the folder in use, or with the one just picked. */
@Composable
internal fun DataProblem(data: DataUi) {
    val trouble = data.trouble
    val text =
        when {
            data.error -> stringResource(R.string.err_data_folder)
            trouble != null -> LocalResources.current.textOf(trouble)
            data.unreadable.isNotEmpty() ->
                stringResource(R.string.data_files_unreadable, data.unreadable.joinToString(", "))
            else -> return
        }
    // What a restore couldn't read stays here until the folder changes, so it isn't an alarm.
    Small(text, color = if (data.error || trouble != null) Tokens.Error else Tokens.TextSecondary)
}

@Composable
private fun Buttons(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun Secondary(
    label: Int,
    working: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick, enabled = !working) { Text(stringResource(label), color = Tokens.LinkPressed) }
}
