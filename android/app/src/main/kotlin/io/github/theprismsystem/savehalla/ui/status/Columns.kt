package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.layout.Row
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

/** The widths that line up the emulators and the states of all rows. */
internal class Columns(
    val emulator: Dp,
    val state: Dp,
)

/** Null where the list is too narrow for columns. The rows then have a second line. */
internal fun columnsFor(width: Dp): Columns? =
    when {
        width >= 620.dp -> Columns(176.dp, 150.dp)
        width >= 440.dp -> Columns(104.dp, 122.dp)
        else -> null
    }

/** [about], such as the emulator, and the [state] in their columns. */
@Composable
internal fun Cells(
    columns: Columns?,
    about: String,
    state: String,
    color: Color,
) {
    if (columns == null) return
    Cell(about, Modifier.width(columns.emulator))
    Cell(state, Modifier.width(columns.state), color)
}

/** The same under the title, where there are no columns. */
@Composable
internal fun SecondLine(
    columns: Columns?,
    about: String,
    state: String,
    color: Color,
) {
    if (columns != null) return
    Row {
        Cell(about, Modifier.weight(1f, fill = false))
        Cell(" · ")
        Cell(state, color = color)
    }
}

@Composable
private fun Cell(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Tokens.TextSecondary,
) = Text(
    text,
    modifier,
    style = MaterialTheme.typography.bodySmall,
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)
