package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Small text, for what explains or adds to the text above it. */
@Composable
internal fun Small(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Tokens.TextSecondary,
) = Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color)
