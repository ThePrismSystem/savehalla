package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** A switch that only shows whether its row is [on]. The row itself takes the tap. */
@Composable
internal fun AppSwitch(
    on: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = Switch(
    on,
    onCheckedChange = null,
    modifier = modifier,
    enabled = enabled,
    colors = SwitchDefaults.colors(checkedTrackColor = Tokens.Primary, checkedThumbColor = Tokens.Ground),
)
