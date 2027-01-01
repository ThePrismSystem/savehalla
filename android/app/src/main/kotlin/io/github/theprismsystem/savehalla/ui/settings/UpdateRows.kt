package io.github.theprismsystem.savehalla.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.update.AutoBlock
import io.github.theprismsystem.savehalla.ui.status.time
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import io.github.theprismsystem.savehalla.ui.update.ProgressBar
import io.github.theprismsystem.savehalla.ui.update.UpdateUi
import io.github.theprismsystem.savehalla.ui.update.problemText
import io.github.theprismsystem.savehalla.ui.update.stepText

/** The version, whether there is a newer one, and how the last check or update went. */
@Composable
internal fun UpdateRow(
    state: UpdateUi,
    actions: UpdateActions,
) {
    val step = state.step
    val newest = state.newest
    val problem = state.state.problem
    SettingRow(
        stringResource(R.string.settings_updates),
        updateHelp(state),
        below = {
            if (step != null) {
                ProgressBar(step, Modifier.fillMaxWidth().padding(top = 8.dp))
            } else if (problem != null) {
                val text = stringResource(problemText(problem))
                Text(text, style = MaterialTheme.typography.bodySmall, color = Tokens.Error)
            }
        },
    ) {
        if (step != null) return@SettingRow
        if (newest != null) {
            val label = if (problem == null) R.string.action_see_whats_new else R.string.action_try_again
            Button(actions.onOpen) { Text(stringResource(label)) }
        } else {
            val label = if (problem == null) R.string.action_check_now else R.string.action_try_again
            OutlinedButton(actions.onCheck, border = BorderStroke(1.dp, Tokens.Primary)) {
                Text(stringResource(label), color = Tokens.LinkPressed)
            }
        }
    }
}

@Composable
private fun updateHelp(state: UpdateUi): String {
    val newest = state.newest
    val checked = state.state.checkedAtMs
    return when {
        state.step != null -> stepText(state.step, newest?.version.orEmpty())
        newest != null -> stringResource(R.string.settings_updates_ready, newest.version, state.version)
        checked == 0L -> stringResource(R.string.settings_updates_unchecked, state.version)
        else -> stringResource(R.string.settings_updates_newest, state.version, time(checked, state.nowMs))
    }
}

/** Off and out of reach while something else keeps SaveHalla from updating itself, which the row tells. */
@Composable
internal fun AutoUpdateRow(
    state: UpdateUi,
    onChange: (Boolean) -> Unit,
) {
    val help =
        when (state.block) {
            AutoBlock.RUN_SCRIPT -> R.string.settings_auto_update_by_hand
            AutoBlock.OTHER_INSTALLER -> R.string.settings_auto_update_other
            AutoBlock.ANDROID_ASKS -> R.string.settings_auto_update_asks
            AutoBlock.NOT_ALLOWED -> R.string.settings_auto_update_allow
            null -> R.string.settings_auto_update_help
        }
    val on = state.auto && state.block == null
    // Selecting it asks for what is missing.
    val enabled = state.block == null || state.block == AutoBlock.NOT_ALLOWED
    SettingRow(
        stringResource(R.string.settings_auto_update),
        stringResource(help),
        Modifier.toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        Switch(
            on,
            null,
            enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = Tokens.Primary, checkedThumbColor = Tokens.Ground),
        )
    }
}
