package io.github.theprismsystem.savehalla.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.ShareTarget
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.status.Page
import io.github.theprismsystem.savehalla.ui.status.PanelState
import io.github.theprismsystem.savehalla.ui.status.Small
import io.github.theprismsystem.savehalla.ui.status.time
import io.github.theprismsystem.savehalla.ui.theme.Tokens

const val KEEP_SAME_TAG = "keep-same"

/** The emulators that can use the save of [row]'s game, to copy it once or to keep their saves the same. */
@Composable
internal fun UsePage(
    row: StatusRow,
    now: Long,
    panel: PanelState,
    modifier: Modifier,
) {
    val use = panel.use
    val state = use.state
    val copies = use.chosen.size
    val footer = @Composable {
        Button(use::copy, enabled = copies > 0 && state?.working == false) {
            Text(
                if (copies == 0) {
                    stringResource(R.string.use_copy)
                } else {
                    pluralStringResource(R.plurals.use_copy_to, copies, copies)
                },
            )
        }
    }
    val title = stringResource(R.string.action_use)
    Page(title, row, panel, modifier, footer.takeIf { state != null && !state.same && state.rows.isNotEmpty() }) {
        when {
            state == null -> CircularProgressIndicator(color = Tokens.Primary)
            state.rows.isEmpty() -> Small(stringResource(R.string.use_none))
            else -> Choices(state, now, use)
        }
    }
}

@Composable
private fun Choices(
    state: UseUiState,
    now: Long,
    use: UsePanel,
) = Column {
    val at = state.atMs
    Text(
        when {
            state.same -> stringResource(R.string.use_same_body)
            at == null -> stringResource(R.string.use_body, state.from)
            else -> stringResource(R.string.use_body_at, state.from, time(at, now))
        },
        Modifier.padding(bottom = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = Tokens.Text,
    )
    state.rows.forEachIndexed { index, row ->
        val picked = !use.onSwitch && index == use.picked
        Emulator(row, state, now, picked, row.pkg in use.chosen) { use.toggle(row.pkg) }
    }
    KeepSame(state, use.onSwitch, use.onKeepSame)
    if (state.working) Small(stringResource(R.string.use_working))
    if (state.sourceOpen) Small(stringResource(R.string.use_source_open, state.from), Tokens.NeedsAnswer)
    Small(stringResource(R.string.use_states))
}

@Composable
private fun Emulator(
    row: UseRow,
    state: UseUiState,
    now: Long,
    picked: Boolean,
    chosen: Boolean,
    onToggle: () -> Unit,
) {
    val has = row.has == ShareTarget.Has.SAME_SAVE
    val choose = if (state.same || has) null else onToggle
    Row(
        Modifier
            .picked(picked)
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(
                if (choose == null) {
                    Modifier
                } else {
                    Modifier.toggleable(chosen, enabled = !state.working, role = Role.Checkbox) { choose() }
                },
            ).padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (choose != null) {
            Checkbox(
                chosen,
                onCheckedChange = null,
                colors =
                    CheckboxDefaults.colors(
                        checkedColor = Tokens.Primary,
                        checkmarkColor = Tokens.Ground,
                        uncheckedColor = Tokens.Outline,
                    ),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(row.name, style = MaterialTheme.typography.labelLarge, color = Tokens.Text)
            val failed = row.outcome != null && !has
            Small(detail(row, state.same), if (failed) Tokens.Error else Tokens.TextSecondary)
        }
        row.atMs?.let { Small(time(it, now)) }
        if (row.has == ShareTarget.Has.NO_SAVE) Small(stringResource(R.string.use_no_save))
    }
}

/** What the copy does in the emulator of [row], or did. */
@Composable
private fun detail(
    row: UseRow,
    same: Boolean,
): String {
    val outcome = row.outcome
    return when {
        row.has == ShareTarget.Has.SAME_SAVE -> stringResource(R.string.use_has)
        outcome == CopyOutcome.Open -> stringResource(R.string.use_open, row.name)
        outcome == CopyOutcome.NoSave -> stringResource(R.string.use_unread)
        outcome is CopyOutcome.Failed -> outcome.message
        same -> stringResource(R.string.use_later)
        row.has == ShareTarget.Has.NO_SAVE -> stringResource(R.string.use_starts)
        else -> stringResource(R.string.use_replaces)
    }
}

@Composable
private fun KeepSame(
    state: UseUiState,
    picked: Boolean,
    onChange: (Boolean) -> Unit,
) = Row(
    Modifier
        .padding(top = 8.dp, bottom = 8.dp)
        .picked(picked)
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .testTag(KEEP_SAME_TAG)
        .toggleable(state.same, enabled = !state.working, role = Role.Switch, onValueChange = onChange)
        .padding(4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(stringResource(R.string.use_keep), style = MaterialTheme.typography.labelLarge, color = Tokens.Text)
        Small(stringResource(R.string.use_keep_detail))
    }
    Switch(
        state.same,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(checkedTrackColor = Tokens.Primary, checkedThumbColor = Tokens.Ground),
    )
}

/** Marks the line the gamepad is on, and keeps it in view. */
@Composable
private fun Modifier.picked(on: Boolean): Modifier {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(on) { if (on) view.bringIntoView() }
    return bottomDivider()
        .bringIntoViewRequester(view)
        .then(if (on) Modifier.background(Tokens.Selected, RoundedCornerShape(6.dp)) else Modifier)
        .semantics { selected = on }
}
