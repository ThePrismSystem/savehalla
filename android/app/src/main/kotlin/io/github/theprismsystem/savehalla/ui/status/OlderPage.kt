package io.github.theprismsystem.savehalla.ui.status

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import io.github.theprismsystem.savehalla.ui.versions.VersionsMessage

/** The saves of one game to go back to: RomM's, then the backups on this device. */
@Composable
internal fun OlderPage(
    row: StatusRow,
    state: StatusUiState,
    panel: PanelState,
    modifier: Modifier,
) = Page(stringResource(R.string.action_older_saves), row, panel, modifier) {
    val older = panel.older
    val rows = older?.rows
    older?.message?.let { Message(it) }
    if (rows == null) {
        CircularProgressIndicator(color = Tokens.Primary)
    } else if (rows.isEmpty() && older.message == null) {
        Small(stringResource(R.string.versions_empty))
    }
    panel.saves.forEachIndexed { index, save ->
        if (index == 0 && save is OlderSave.InRomm) Heading(stringResource(R.string.versions_in_romm))
        if (save is OlderSave.Backup && index == rows.orEmpty().size) {
            Heading(stringResource(if (state.onThor) R.string.versions_copies_thor else R.string.versions_copies_title))
            Small(stringResource(R.string.versions_copies_help))
        }
        Save(save, originOf(save, state.onThor, newest = index == 0), index == panel.picked) { panel.ask(index) }
    }
}

/** Asks whether to put back the save the player picked. */
@Composable
internal fun ConfirmPage(
    row: StatusRow,
    state: StatusUiState,
    panel: PanelState,
    modifier: Modifier,
) {
    val buttons = @Composable {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(panel::restore) { Text(stringResource(R.string.versions_restore)) }
            Quiet(stringResource(R.string.action_cancel), panel::back)
        }
    }
    Page(stringResource(R.string.versions_confirm_title), row, panel, modifier, buttons) {
        val save = panel.confirming ?: return@Page
        Text(dateTime(save.atMs), style = MaterialTheme.typography.headlineSmall, color = Tokens.Text)
        Small(originOf(save, state.onThor, newest = panel.picked == 0))
        val body =
            if (save is OlderSave.Backup) R.string.versions_confirm_copy_body else R.string.versions_confirm_body
        Text(
            stringResource(body),
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = Tokens.Text,
        )
    }
}

private val OlderSave.atMs: Long
    get() =
        when (this) {
            is OlderSave.InRomm -> row.atMs
            is OlderSave.Backup -> row.atMs
        }

/** Which device a save in RomM is from, or what a backup is of. */
@Composable
private fun originOf(
    save: OlderSave,
    onThor: Boolean,
    newest: Boolean,
): String =
    when (save) {
        is OlderSave.InRomm -> {
            val here = stringResource(if (onThor) R.string.this_thor_inline else R.string.this_device_inline)
            stringResource(
                if (newest) R.string.versions_from_newest else R.string.versions_from,
                save.row.device ?: here,
            )
        }
        is OlderSave.Backup ->
            save.row.slot?.let { stringResource(R.string.slot_state_in, it) } ?: stringResource(R.string.slot_save)
    }

@Composable
private fun Heading(text: String) =
    Text(
        text,
        Modifier.padding(top = 10.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = Tokens.TextSecondary,
    )

@Composable
private fun Save(
    save: OlderSave,
    origin: String,
    picked: Boolean,
    onRestore: () -> Unit,
) {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(picked) { if (picked) view.bringIntoView() }
    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(view)
            .heightIn(min = 52.dp)
            .then(if (picked) Modifier.background(Tokens.Selected, shape) else Modifier)
            .semantics { selected = picked }
            .padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(dateTime(save.atMs), style = MaterialTheme.typography.bodyMedium, color = Tokens.Text)
            Small(origin)
        }
        OutlinedButton(onRestore, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.versions_restore), color = Tokens.LinkPressed)
        }
    }
}

@Composable
internal fun Message(message: VersionsMessage) {
    val text =
        when (message) {
            VersionsMessage.Working -> stringResource(R.string.versions_working)
            VersionsMessage.Restored -> stringResource(R.string.versions_restored)
            VersionsMessage.Unreachable -> stringResource(R.string.versions_unreachable)
            VersionsMessage.SignIn -> stringResource(R.string.versions_sign_in)
            VersionsMessage.Incomplete -> stringResource(R.string.versions_incomplete)
            is VersionsMessage.Running -> stringResource(R.string.versions_running, message.emulator)
            is VersionsMessage.Failed -> stringResource(R.string.versions_failed, message.reason)
        }
    val fine = message == VersionsMessage.Restored || message == VersionsMessage.Working
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (fine) Tokens.Text else Tokens.Error)
}

@Composable
private fun dateTime(ms: Long): String =
    DateUtils.formatDateTime(
        LocalContext.current,
        ms,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
    )
