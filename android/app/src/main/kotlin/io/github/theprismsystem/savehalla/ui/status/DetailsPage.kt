package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.GameDetails
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.shell.topDivider
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** How the game was found, and where its files are. */
@Composable
internal fun DetailsPage(
    row: StatusRow,
    state: StatusUiState,
    details: GameDetails,
    panel: PanelState,
    size: PanelSize,
    modifier: Modifier,
) = Page(stringResource(R.string.action_details), row, panel, modifier) {
    facts(row, state, details).forEach { (label, value) -> Fact(label, value, size == PanelSize.SCREEN) }
}

@Composable
private fun facts(
    row: StatusRow,
    state: StatusUiState,
    details: GameDetails,
): List<Pair<String, String>> {
    val device = stringResource(if (state.onThor) R.string.this_thor_inline else R.string.this_device_inline)
    val without = if (details.synced || row.kind == RowKind.ONLY_IN_ROMM) R.string.slot_none else R.string.slot_unread
    return listOfNotNull(
        foundBy(row)?.let { stringResource(R.string.details_found) to it },
        row.matchedBy?.let { stringResource(R.string.details_name) to row.title },
        stringResource(R.string.details_save, device) to
            details.savePlaces.joinToString("\n").ifEmpty { stringResource(without) },
        details.statePlaces.takeIf { it.isNotEmpty() }?.let {
            stringResource(R.string.details_states, device) to it.joinToString("\n")
        },
        stringResource(R.string.details_file) to GameDetails.shownPath(row.path),
        details.emulatorVersion?.takeIf { it.isNotBlank() && !row.sharesSave }?.let {
            stringResource(R.string.details_version) to "${row.emulator} $it"
        },
        details.core?.let { stringResource(R.string.details_core) to it },
        stringResource(R.string.games_same_save, row.emulator.replace(" + ", " and "))
            .takeIf { row.sharesSave }
            ?.let { stringResource(R.string.details_shared) to it },
        details.slot?.let { stringResource(R.string.details_slot) to it },
        stringResource(R.string.details_last) to lastSync(details, state.nowMs),
    )
}

@Composable
private fun lastSync(
    details: GameDetails,
    now: Long,
): String =
    details.lastSyncMs?.let {
        stringResource(if (details.cameDown) R.string.details_came_down else R.string.details_sent, time(it, now))
    } ?: stringResource(R.string.details_never)

@Composable
private fun Fact(
    label: String,
    value: String,
    beside: Boolean,
) {
    val all =
        Modifier
            .fillMaxWidth()
            .topDivider()
            .padding(vertical = 8.dp)
            .semantics(mergeDescendants = true) {}
    val name = @Composable { modifier: Modifier ->
        Text(label, modifier, style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)
    }
    val text = @Composable { modifier: Modifier ->
        Text(value, modifier, style = MaterialTheme.typography.bodyMedium, color = Tokens.Text)
    }
    if (beside) {
        Row(all, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            name(Modifier.width(160.dp))
            text(Modifier.weight(1f))
        }
    } else {
        Column(all) {
            name(Modifier)
            text(Modifier)
        }
    }
}
