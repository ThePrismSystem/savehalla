package io.github.theprismsystem.savehalla.ui.versions

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * One save in RomM: [atMs] when it was made, [device] the device that sent it, or null for this one.
 * [shared] when it's in the slot two-way sync uses, and not in this device's own.
 */
data class VersionRow(
    val id: Int,
    val atMs: Long,
    val device: String?,
    val shared: Boolean,
)

/** A safety copy on this device, made at [atMs] of the game's save, or of the state in [slot]. */
data class CopyRow(
    val id: String,
    val atMs: Long,
    val slot: Int?,
)

sealed interface VersionsMessage {
    data object Working : VersionsMessage

    data object Restored : VersionsMessage

    data object Unreachable : VersionsMessage

    /** RomM stopped accepting this device's sign-in. */
    data object SignIn : VersionsMessage

    /** The save is a mix until the next sync puts back the one from before. */
    data object Incomplete : VersionsMessage

    data class Running(
        val emulator: String,
    ) : VersionsMessage

    data class Failed(
        val reason: String,
    ) : VersionsMessage
}

/** [rows] are RomM's versions, null while it's asked. [copies] are the safety copies on this device. */
data class VersionsUiState(
    val title: String,
    val rows: List<VersionRow>?,
    val message: VersionsMessage? = null,
    val copies: List<CopyRow> = emptyList(),
)

data class VersionsActions(
    val onRestore: (Int) -> Unit = {},
    val onClose: () -> Unit = {},
    val onRestoreCopy: (String) -> Unit = {},
)

/** A restore the player is asked to confirm. */
private class Confirming(
    val atMs: Long,
    val body: Int,
    val restore: () -> Unit,
)

@Composable
fun VersionsScreen(
    state: VersionsUiState,
    actions: VersionsActions,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = actions.onClose)
    var confirming by remember { mutableStateOf<Confirming?>(null) }
    Column(
        modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(start = 40.dp, end = 40.dp, top = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(R.string.versions_title, state.title),
            style = MaterialTheme.typography.titleLarge,
            color = Tokens.Text,
        )
        state.message?.let { Message(it) }
        Saves(state, actions) { confirming = it }
    }
    confirming?.let { asked ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(stringResource(R.string.versions_confirm_title, time(asked.atMs))) },
            text = { Text(stringResource(asked.body)) },
            confirmButton = {
                TextButton({
                    confirming = null
                    asked.restore()
                }) { Text(stringResource(R.string.versions_restore)) }
            },
            dismissButton = { TextButton({ confirming = null }) { Text(stringResource(R.string.action_cancel)) } },
            containerColor = Tokens.SurfaceHigh,
        )
    }
}

/** RomM's versions, then the copies on this device. */
@Composable
private fun Saves(
    state: VersionsUiState,
    actions: VersionsActions,
    onAsk: (Confirming) -> Unit,
) {
    val rows = state.rows
    val enabled = state.message != VersionsMessage.Working
    LazyColumn(Modifier.fillMaxWidth()) {
        if (rows == null) {
            item { CircularProgressIndicator(color = Tokens.Primary) }
        } else if (rows.isEmpty() && state.message == null) {
            item { Note(stringResource(R.string.versions_empty)) }
        }
        items(rows.orEmpty(), key = { it.id }) { row ->
            val device = row.device ?: stringResource(R.string.this_device)
            val slot = stringResource(if (row.shared) R.string.versions_slot_shared else R.string.versions_slot_own)
            Save(stringResource(R.string.versions_row, time(row.atMs), device, slot), enabled) {
                onAsk(Confirming(row.atMs, R.string.versions_confirm_body) { actions.onRestore(row.id) })
            }
        }
        if (state.copies.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.versions_copies_title),
                    Modifier.padding(top = 18.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = Tokens.Text,
                )
                Note(stringResource(R.string.versions_copies_help))
            }
        }
        items(state.copies, key = { it.id }) { copy ->
            val at = time(copy.atMs)
            Save(copy.slot?.let { stringResource(R.string.versions_copy_state, at, it) } ?: at, enabled) {
                onAsk(Confirming(copy.atMs, R.string.versions_confirm_copy_body) { actions.onRestoreCopy(copy.id) })
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)

@Composable
private fun Save(
    label: String,
    enabled: Boolean,
    onRestore: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .bottomDivider()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = Tokens.Text,
        )
        OutlinedButton(onRestore, enabled = enabled, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.versions_restore), color = Tokens.LinkPressed)
        }
    }
}

@Composable
private fun Message(message: VersionsMessage) {
    val text =
        when (message) {
            VersionsMessage.Working -> null
            VersionsMessage.Restored -> stringResource(R.string.versions_restored)
            VersionsMessage.Unreachable -> stringResource(R.string.versions_unreachable)
            VersionsMessage.SignIn -> stringResource(R.string.versions_sign_in)
            VersionsMessage.Incomplete -> stringResource(R.string.versions_incomplete)
            is VersionsMessage.Running -> stringResource(R.string.versions_running, message.emulator)
            is VersionsMessage.Failed -> stringResource(R.string.versions_failed, message.reason)
        }
    if (text == null) {
        CircularProgressIndicator(color = Tokens.Primary)
    } else {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (message is VersionsMessage.Restored) Tokens.Text else Tokens.Error,
        )
    }
}

@Composable
private fun time(ms: Long): String =
    DateUtils.formatDateTime(
        LocalContext.current,
        ms,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
    )
