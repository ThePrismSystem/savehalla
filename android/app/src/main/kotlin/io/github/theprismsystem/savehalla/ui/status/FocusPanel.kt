package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Everything known of one game's saves. Each text says one thing. */
@Composable
internal fun FocusPanel(
    row: StatusRow,
    state: StatusUiState,
    actions: StatusActions,
    modifier: Modifier,
    scrolls: Boolean = false,
) {
    val details = state.details[row.key]
    Surface(
        modifier,
        shape = RoundedCornerShape(12.dp),
        color = Tokens.Surface,
        border = BorderStroke(1.dp, Tokens.OutlineVariant),
    ) {
        Column(
            (if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(row.title, style = MaterialTheme.typography.titleMedium, color = Tokens.Text)
                Small(listOf(row.emulator, row.console).filter { it.isNotEmpty() }.joinToString(" · "))
            }
            if (!row.kind.asks && !row.kind.notBackedUp) Slots(details, state)
            State(row, state.nowMs)
            Contents(row, details)
            uploadText(row)?.let { Small(it) }
            foundBy(row)?.takeIf { !row.kind.asks }?.let {
                Column {
                    Small(stringResource(R.string.found_label))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Tokens.Text)
                }
            }
            if (row.sharesSave) Small(stringResource(R.string.games_same_save, row.emulator.replace(" + ", " and ")))
            Buttons(row, actions)
        }
    }
}

@Composable
private fun Small(
    text: String,
    color: Color = Tokens.TextSecondary,
) = Text(text, style = MaterialTheme.typography.bodySmall, color = color)

/** When the save on each side was made. A question shows both copies itself when it opens. */
@Composable
private fun Slots(
    details: FocusDetails?,
    state: StatusUiState,
) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    val device = stringResource(if (state.onThor) R.string.this_thor else R.string.this_device)
    SlotCard(device, details?.deviceAtMs, null, state.nowMs, Modifier.weight(1f))
    val versions = details?.versions?.let { pluralStringResource(R.plurals.slot_versions, it, it) }
    SlotCard(stringResource(R.string.romm), details?.rommAtMs, versions, state.nowMs, Modifier.weight(1f))
}

@Composable
private fun State(
    row: StatusRow,
    now: Long,
) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    if (row.kind.notBackedUp) {
        Text(
            stringResource(R.string.filter_not_backed_up),
            style = MaterialTheme.typography.labelLarge,
            color = Tokens.Text,
        )
    }
    val color =
        when {
            row.kind.asks || row.kind == RowKind.FAILED -> colorOf(row.kind)
            row.kind.notBackedUp -> Tokens.TextSecondary
            else -> Tokens.Text
        }
    Text(fullState(row, now), style = MaterialTheme.typography.bodyMedium, color = color)
    row.problem?.let { Small(it) }
}

@Composable
private fun Contents(
    row: StatusRow,
    details: FocusDetails?,
) {
    val version = details?.emulatorVersion?.takeIf { it.isNotBlank() && details.rommAtMs != null && !row.sharesSave }
    val slots = details?.stateSlots.orEmpty().sorted()
    if (version == null && slots.isEmpty()) return
    Column {
        version?.let { Small(stringResource(R.string.detail_saved_with, row.emulator, it)) }
        if (slots.isNotEmpty()) {
            Small(pluralStringResource(R.plurals.detail_states, slots.size, slots.joinToString(", ")))
        }
    }
}

@Composable
private fun Buttons(
    row: StatusRow,
    actions: StatusActions,
) {
    if (!canUpload(row) && !row.kind.asks && !hasOlderSaves(row)) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (row.kind.asks) Button({ actions.onOpen(row) }) { Text(stringResource(R.string.action_answer)) }
        if (canUpload(row)) Button({ actions.onUploadNow(row) }) { Text(stringResource(R.string.action_upload_now)) }
        if (hasOlderSaves(row)) {
            OutlinedButton({ actions.onOlderSaves(row) }, border = BorderStroke(1.dp, Tokens.Outline)) {
                Text(stringResource(R.string.action_older_saves), color = Tokens.Link)
            }
        }
    }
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
