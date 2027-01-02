package io.github.theprismsystem.savehalla.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.text
import io.github.theprismsystem.savehalla.ui.status.time
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import io.github.theprismsystem.savehalla.work.offersStartFile

@Composable
internal fun HelperCard(
    state: SettingsUiState,
    actions: SettingsActions,
    modifier: Modifier,
) {
    val helper = state.helper
    Surface(
        modifier,
        shape = RoundedCornerShape(12.dp),
        color = Tokens.Surface,
        border = BorderStroke(1.dp, Tokens.OutlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.size(10.dp).background(if (helper.running) Tokens.Running else Tokens.Error, CircleShape),
                ) {}
                Text(
                    stringResource(if (helper.running) R.string.helper_running else R.string.helper_stopped),
                    style = MaterialTheme.typography.titleMedium,
                    color = Tokens.Text,
                )
            }
            if (!helper.running) WhyStopped(state, actions.onStartFile)
            if (helper.running && helper.startedAtMs != null) {
                val starter = starterName(helper.starter)
                val watching = state.settings.watched.size
                Text(
                    pluralStringResource(
                        R.plurals.helper_detail,
                        watching,
                        starter,
                        time(helper.startedAtMs, state.nowMs),
                        watching,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tokens.TextSecondary,
                )
            }
            rootName(
                state.settings.starter ?: helper.starter,
            )?.let { Fact(stringResource(R.string.settings_root_from), it) }
            Fact(stringResource(R.string.settings_uploads_today), state.uploadsToday.toString())
            state.lastCheckMs?.let { Fact(stringResource(R.string.settings_last_check), time(it, state.nowMs)) }
            OutlinedButton(actions.onRestartHelper, border = BorderStroke(1.dp, Tokens.Primary)) {
                Text(stringResource(R.string.action_restart_helper), color = Tokens.LinkPressed)
            }
        }
    }
}

/** Why the last start didn't work, with the start file as the other way where root failed. */
@Composable
private fun WhyStopped(
    state: SettingsUiState,
    onStartFile: () -> Unit,
) {
    val usesFile = state.settings.starter == StartFile.STARTER
    val problem = state.helper.problem ?: LaunchResult.NeedsTap.takeIf { usesFile }
    problem?.text()?.let {
        Text(
            stringResource(it.id, it.detail),
            style = MaterialTheme.typography.bodySmall,
            color = Tokens.TextSecondary,
        )
    }
    if (problem?.offersStartFile() == true) {
        OutlinedButton(onStartFile, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.starter_script), color = Tokens.LinkPressed)
        }
    }
}

@Composable
private fun Fact(
    label: String,
    value: String,
) {
    Row {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Tokens.TextSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, color = Tokens.Text)
    }
}

@Composable
private fun starterName(starter: String?): String =
    when (starter) {
        THOR -> stringResource(R.string.starter_thor)
        SU -> stringResource(R.string.starter_su)
        StartFile.STARTER -> stringResource(R.string.starter_script)
        else -> starter.orEmpty()
    }

@Composable
private fun rootName(starter: String?): String? =
    when (starter) {
        THOR -> stringResource(R.string.root_thor)
        SU -> stringResource(R.string.root_su)
        StartFile.STARTER -> stringResource(R.string.starter_script)
        else -> null
    }

private const val THOR = "thor"
private const val SU = "su"
