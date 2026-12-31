package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The widths that line up the emulators and the states of all rows. None for the emulators where space is short. */
internal class Columns(
    val emulator: Dp?,
    val state: Dp,
)

internal fun columnsFor(width: Dp): Columns =
    when {
        width >= 620.dp -> Columns(176.dp, 150.dp)
        width >= 440.dp -> Columns(104.dp, 122.dp)
        else -> Columns(null, 100.dp)
    }

@Composable
internal fun Cell(
    text: String,
    width: Dp,
    color: Color = Tokens.TextSecondary,
) = Text(
    text,
    Modifier.width(width),
    style = MaterialTheme.typography.bodySmall,
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)
