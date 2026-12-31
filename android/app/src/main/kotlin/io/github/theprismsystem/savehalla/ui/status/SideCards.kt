package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.GameDetails
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.SaveTimes
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** When the latest save and save state on each side were made, and which way they go. */
@Composable
internal fun Sides(
    row: StatusRow,
    state: StatusUiState,
    details: GameDetails,
    size: PanelSize,
) {
    val (here, romm) = slotsOf(row.kind)
    val roomy = size == PanelSize.SCREEN
    val states = details.device.stateAtMs != null || details.romm.stateAtMs != null
    val away = row.kind == RowKind.ONLY_IN_ROMM
    val none = stringResource(R.string.slot_none)
    val kept = details.kept?.takeIf { it > 0 }
    Row(
        Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(if (roomy) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val device = stringResource(if (state.onThor) R.string.this_thor else R.string.this_device)
        Side(device, { DeviceMark(here) }, roomy) {
            // Until a sync has looked, nothing here tells when the save was made.
            val unread = if (details.synced || away) none else stringResource(R.string.slot_unread)
            Entry(stringResource(R.string.slot_save), details.device.saveAtMs, unread, state.nowMs, roomy)
            if (states) StateEntry(details.device, none, state.nowMs, roomy)
        }
        if (roomy) Arrow(here, romm)
        Side(stringResource(R.string.romm), { RommMark(romm) }, roomy) {
            val label =
                kept?.let { pluralStringResource(R.plurals.slot_save_kept, it, it) }
                    ?: stringResource(R.string.slot_save)
            val known = if (away && details.kept == null) stringResource(R.string.slot_in_romm) else none
            Entry(label, details.romm.saveAtMs, known, state.nowMs, roomy)
            if (states) StateEntry(details.romm, none, state.nowMs, roomy)
        }
    }
}

@Composable
private fun RowScope.Side(
    name: String,
    mark: @Composable () -> Unit,
    roomy: Boolean,
    content: @Composable () -> Unit,
) = Column(
    Modifier
        .weight(1f)
        .fillMaxHeight()
        .background(Tokens.Selected, RoundedCornerShape(8.dp))
        .padding(horizontal = if (roomy) 14.dp else 10.dp, vertical = if (roomy) 12.dp else 8.dp)
        .semantics(mergeDescendants = true) {},
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        mark()
        Text(name, style = MaterialTheme.typography.labelLarge, color = Tokens.Text)
    }
    content()
}

@Composable
private fun StateEntry(
    times: SaveTimes,
    none: String,
    now: Long,
    roomy: Boolean,
) {
    val label =
        times.stateSlot?.let { stringResource(R.string.slot_state_in, it) } ?: stringResource(R.string.slot_state)
    Entry(label, times.stateAtMs, none, now, roomy)
}

@Composable
private fun Entry(
    label: String,
    atMs: Long?,
    without: String,
    now: Long,
    roomy: Boolean,
) = Column {
    Text(label, style = MaterialTheme.typography.labelSmall, color = Tokens.TextSecondary)
    Text(
        atMs?.let { slotTime(it, now) } ?: AnnotatedString(without),
        style = if (roomy) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        color = if (atMs == null) Tokens.TextSecondary else Tokens.Text,
        maxLines = 1,
    )
}
