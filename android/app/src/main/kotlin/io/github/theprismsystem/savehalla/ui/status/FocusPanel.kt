package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.theme.Tokens

@Composable
internal fun FocusPanel(
    row: StatusRow,
    state: StatusUiState,
    actions: StatusActions,
    modifier: Modifier,
) {
    val details = state.details[row.key]
    Surface(
        modifier,
        shape = RoundedCornerShape(12.dp),
        color = Tokens.Surface,
        border = BorderStroke(1.dp, Tokens.OutlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(row.title, style = MaterialTheme.typography.titleMedium, color = Tokens.Text)
            details?.platform?.let {
                Text(
                    stringResource(R.string.focus_platform, row.emulator, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tokens.TextSecondary,
                )
            }
            if (row.kind.asks) {
                // The question comes first. The conflict choice shows both copies when it opens.
                Text(
                    rowLine(row, state.nowMs),
                    Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Tokens.NeedsAnswer,
                )
            } else {
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val device = stringResource(if (state.onThor) R.string.this_thor else R.string.this_device)
                    SlotCard(device, details?.deviceAtMs, null, state.nowMs, Modifier.weight(1f))
                    val versions = details?.versions?.let { pluralStringResource(R.plurals.slot_versions, it, it) }
                    SlotCard(
                        stringResource(R.string.romm),
                        details?.rommAtMs,
                        versions,
                        state.nowMs,
                        Modifier.weight(1f),
                    )
                }
            }
            contents(row, details).takeIf { it.isNotEmpty() }?.let {
                Text(
                    it,
                    Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tokens.TextSecondary,
                )
            }
            if (canUpload(row)) {
                Button({ actions.onUploadNow(row) }, Modifier.padding(top = 14.dp)) {
                    Text(stringResource(R.string.action_upload_now))
                }
            }
        }
    }
}

@Composable
private fun contents(
    row: StatusRow,
    details: FocusDetails?,
): String {
    val save =
        details?.emulatorVersion?.takeIf { it.isNotBlank() && details.rommAtMs != null }?.let {
            stringResource(R.string.focus_contents_save, row.emulator, it)
        }
    val states =
        details?.stateSlots?.takeIf { it.isNotEmpty() }?.let {
            pluralStringResource(R.plurals.focus_contents_states, it.size, it.sorted().joinToString(", "))
        }
    val copies =
        when (row.kind) {
            RowKind.UPLOADED -> stringResource(R.string.focus_copies_match)
            RowKind.UPLOADING, RowKind.WAITING -> stringResource(R.string.focus_copy_waiting)
            RowKind.QUEUED -> stringResource(R.string.focus_queued)
            RowKind.FAILED ->
                row.problem?.let { stringResource(R.string.focus_failed_why, it) }
                    ?: stringResource(R.string.focus_failed)
            else -> null
        }
    return listOfNotNull(save, states, copies).joinToString(" ")
}

@Composable
internal fun SlotCard(
    label: String,
    atMs: Long?,
    footer: String?,
    now: Long,
    modifier: Modifier,
) {
    Column(modifier.background(Tokens.Selected, RoundedCornerShape(8.dp)).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Tokens.TextSecondary)
        if (atMs != null) {
            Text(
                slotTime(atMs, now),
                style = MaterialTheme.typography.headlineSmall,
                color = Tokens.Text,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            Text(
                stringResource(R.string.slot_empty),
                Modifier.padding(vertical = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.TextSecondary,
            )
        }
        footer?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Tokens.TextSecondary) }
    }
}
