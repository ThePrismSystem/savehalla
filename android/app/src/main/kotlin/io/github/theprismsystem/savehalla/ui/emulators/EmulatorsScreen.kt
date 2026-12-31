package io.github.theprismsystem.savehalla.ui.emulators

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.emulators.EmulatorRow
import io.github.theprismsystem.savehalla.ui.shell.EvenSegments
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.theme.Tokens

data class EmulatorsUiState(
    val supported: List<EmulatorRow>,
    val unsupported: List<EmulatorRow>,
    /** The profile chosen for each package that has several. */
    val chosenProfiles: Map<String, String>,
    /** Whether each game has the same save in all emulators. Null without emulators that could share one. */
    val same: Boolean? = null,
    /** The names of the emulators that can use each package's saves. */
    val partners: Map<String, List<String>> = emptyMap(),
)

data class EmulatorsActions(
    val onWatch: (String, Boolean) -> Unit = { _, _ -> },
    val onProfile: (String, String) -> Unit = { _, _ -> },
    val onWatchAll: () -> Unit = {},
    val onSame: (Boolean) -> Unit = {},
)

@Composable
fun EmulatorsScreen(
    state: EmulatorsUiState,
    actions: EmulatorsActions,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize().padding(top = 8.dp)) {
        if (state.supported.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.emu_none_installed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Tokens.TextSecondary,
                )
            }
        } else {
            state.same?.let { item { SameSave(it, actions.onSame) } }
            item { TurnOn(state.supported, actions.onWatchAll) }
        }
        items(state.supported, key = { it.pkg }) { row -> Supported(row, state, actions) }
        if (state.unsupported.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.emu_unsupported_header),
                    Modifier.padding(top = 16.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Tokens.TextSecondary,
                )
            }
            items(state.unsupported, key = { "u:${it.pkg}" }) { row ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .bottomDivider()
                        .padding(vertical = 6.dp),
                ) {
                    Text(row.name, style = MaterialTheme.typography.bodyLarge, color = Tokens.Text)
                    Text(
                        stringResource(R.string.emu_unsupported_detail, row.name),
                        style = MaterialTheme.typography.bodySmall,
                        color = Tokens.TextSecondary,
                    )
                }
            }
        }
    }
}

/** Keeps the save of every game the same in all emulators that can use it. */
@Composable
private fun SameSave(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .bottomDivider()
        .toggleable(on, role = Role.Switch, onValueChange = onChange)
        .padding(vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(stringResource(R.string.emu_same), style = MaterialTheme.typography.bodyLarge, color = Tokens.Text)
        Text(
            stringResource(R.string.emu_same_detail),
            Modifier.widthIn(max = 560.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Tokens.TextSecondary,
        )
    }
    Switch(
        on,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(checkedTrackColor = Tokens.Primary, checkedThumbColor = Tokens.Ground),
    )
}

/** How many of [rows] are on, and a way to turn on the others at once. */
@Composable
private fun TurnOn(
    rows: List<EmulatorRow>,
    onAll: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).bottomDivider(),
    verticalAlignment = Alignment.CenterVertically,
) {
    val on = rows.count { it.watched }
    Text(
        stringResource(R.string.emu_on, on, rows.size),
        Modifier.weight(1f),
        style = MaterialTheme.typography.bodyMedium,
        color = Tokens.TextSecondary,
    )
    if (on < rows.size) TextButton(onAll) { Text(stringResource(R.string.emu_turn_on_all), color = Tokens.Link) }
}

@Composable
private fun Supported(
    row: EmulatorRow,
    state: EmulatorsUiState,
    actions: EmulatorsActions,
) {
    Column(Modifier.fillMaxWidth().bottomDivider().padding(vertical = 6.dp)) {
        val watch = stringResource(R.string.emu_watch, row.name)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(row.watched, role = Role.Switch) { actions.onWatch(row.pkg, it) },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(row.name, style = MaterialTheme.typography.bodyLarge, color = Tokens.Text)
                Text(
                    row.gameCount?.let { pluralStringResource(R.plurals.emu_row_detail, it, row.version, it) }
                        ?: stringResource(R.string.emu_row_version, row.version),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tokens.TextSecondary,
                )
                if (row.notSetUp) {
                    Text(
                        stringResource(R.string.emu_not_set_up),
                        style = MaterialTheme.typography.bodySmall,
                        color = Tokens.TextSecondary,
                    )
                }
                SharesWith(state.partners[row.pkg]?.takeIf { state.same == true && row.watched })
                row.saveRoot?.let {
                    Text(
                        stringResource(R.string.emu_saves_in, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = Tokens.TextSecondary,
                    )
                }
            }
            Switch(
                row.watched,
                onCheckedChange = null,
                modifier = Modifier.semantics { contentDescription = watch },
                colors = SwitchDefaults.colors(checkedTrackColor = Tokens.Primary, checkedThumbColor = Tokens.Ground),
            )
        }
        WithoutFile(row.withoutFile)
        if (row.syncsItself) SyncsItself()
        if (row.profiles.isNotEmpty()) {
            Text(
                stringResource(R.string.emu_profile),
                Modifier.padding(top = 4.dp, bottom = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
            )
            EvenSegments(row.profiles, row.profiles.indexOf(state.chosenProfiles[row.pkg])) {
                actions.onProfile(row.pkg, row.profiles[it])
            }
        }
    }
}

@Composable
private fun SharesWith(names: List<String>?) {
    if (names == null) return
    Text(
        stringResource(R.string.emu_shares, names.joinToString(", ")),
        style = MaterialTheme.typography.bodySmall,
        color = Tokens.TextSecondary,
    )
}

/** The saves here of games in RomM whose file SaveHalla hasn't found, by [titles]. */
@Composable
private fun WithoutFile(titles: List<String>) {
    val first = titles.firstOrNull() ?: return
    val more = titles.size - 1
    Text(
        if (more == 0) {
            stringResource(R.string.emu_without_file, first)
        } else {
            pluralStringResource(R.plurals.emu_without_file_more, more, first, more)
        },
        Modifier.padding(top = 4.dp, bottom = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = Tokens.NeedsAnswer,
    )
}

@Composable
private fun SyncsItself() {
    Text(
        stringResource(R.string.emulators_syncs_itself),
        Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = Tokens.Text,
    )
    Text(
        stringResource(R.string.emulators_syncs_itself_detail),
        Modifier.padding(bottom = 6.dp),
        style = MaterialTheme.typography.bodySmall,
        color = Tokens.TextSecondary,
    )
}
