package io.github.theprismsystem.savehalla.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.text
import io.github.theprismsystem.savehalla.ui.theme.Tokens

private const val THOR = "thor"
private const val SU = "su"

private fun starterAction(starter: String): Int =
    when (starter) {
        THOR -> R.string.action_start_thor
        StartFile.STARTER -> R.string.starter_script
        else -> R.string.action_start_su
    }

/** Starts the helper with a starter this device has. The step moves on once it answers. */
@Composable
internal fun ColumnScope.HelperStep(
    helper: HelperUi,
    onStart: (String) -> Unit,
) {
    Body(stringResource(R.string.setup_helper_body))
    val starters = helper.starters
    // KernelSU and APatch hide su from an app until the player allows it there.
    if (starters != null && starters.none { it == SU || it == THOR }) Body(stringResource(R.string.setup_allow_root))
    when {
        starters == null || helper.starting -> CircularProgressIndicator(Modifier.size(28.dp), color = Tokens.Primary)
        starters.isEmpty() -> Problem(stringResource(R.string.helper_no_root))
        else ->
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                starters.forEachIndexed { index, starter ->
                    val label = stringResource(starterAction(starter))
                    if (index == 0) {
                        PrimaryButton(label, { onStart(starter) })
                    } else {
                        OutlinedButton({ onStart(starter) }, border = BorderStroke(1.dp, Tokens.Primary)) {
                            Text(label, color = Tokens.LinkPressed)
                        }
                    }
                }
            }
    }
    val text = helper.problem?.text()
    when {
        text == null -> Unit
        helper.problem is LaunchResult.NeedsPlayer -> Body(stringResource(text.id, text.detail))
        else -> Problem(stringResource(text.id, text.detail))
    }
}
