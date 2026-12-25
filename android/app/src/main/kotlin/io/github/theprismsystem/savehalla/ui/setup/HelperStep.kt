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
import io.github.theprismsystem.savehalla.ui.theme.Tokens

private const val THOR = "thor"

private fun starterAction(starter: String): Int =
    when (starter) {
        THOR -> R.string.action_start_thor
        StartFile.STARTER -> R.string.starter_script
        else -> R.string.action_start_su
    }

/** Starts the helper with a starter this device has; the step moves on once it answers. */
@Composable
internal fun ColumnScope.HelperStep(
    helper: HelperUi,
    onStart: (String) -> Unit,
) {
    Body(stringResource(R.string.setup_helper_body))
    val starters = helper.starters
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
    when (val problem = helper.problem) {
        LaunchResult.NoRoot -> Problem(stringResource(R.string.helper_no_root))
        LaunchResult.Denied -> Problem(stringResource(R.string.helper_denied))
        is LaunchResult.NoReply -> Problem(stringResource(R.string.helper_no_reply))
        is LaunchResult.Failed -> Problem(stringResource(R.string.helper_failed, problem.reason))
        is LaunchResult.NameTaken -> Problem(stringResource(R.string.helper_name_taken, problem.app))
        is LaunchResult.NeedsPlayer -> Body(stringResource(R.string.setup_script_steps, problem.path))
        else -> Unit
    }
}
