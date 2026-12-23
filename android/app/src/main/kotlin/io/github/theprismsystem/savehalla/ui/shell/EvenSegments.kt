package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * A single-choice segmented button row whose equal segments are as wide as the widest label, so
 * no label is cut short or wrapped.
 */
@Composable
fun EvenSegments(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val widest = with(LocalDensity.current) { labels.maxOf { measurer.measure(it, style).size.width }.toDp() }
    SingleChoiceSegmentedButtonRow(modifier.width((widest + SEGMENT_PADDING) * labels.size)) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selected,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                icon = {},
                colors =
                    SegmentedButtonDefaults.colors(
                        activeContainerColor = Tokens.Primary,
                        activeContentColor = Tokens.Ground,
                        inactiveContainerColor = Color.Transparent,
                        inactiveContentColor = Tokens.LinkPressed,
                        activeBorderColor = Tokens.Primary,
                        inactiveBorderColor = Tokens.Primary,
                    ),
            ) { Text(label, style = style, maxLines = 1, softWrap = false) }
        }
    }
}

private val SEGMENT_PADDING = 40.dp
