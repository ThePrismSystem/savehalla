package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

@Composable
internal fun PrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick,
        modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Tokens.Primary, contentColor = Tokens.Ground),
    ) { Text(label) }
}

/** An outlined button, for what the player needs less often than a [PrimaryButton]. */
@Composable
internal fun SecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(onClick, modifier, enabled = enabled, border = BorderStroke(1.dp, Tokens.Primary)) {
        Text(label, color = Tokens.LinkPressed)
    }
}
