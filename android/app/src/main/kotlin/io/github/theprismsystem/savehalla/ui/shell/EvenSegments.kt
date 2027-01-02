package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * A single choice, as a row of equal segments that are as wide as the widest label. When that is wider than the
 * screen has room for, the choices are under each other, so no label is cut short.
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
    val width = (widest + SEGMENT_PADDING) * labels.size
    BoxWithConstraints(modifier) {
        if (width <= maxWidth) Segments(labels, selected, width, onSelect) else Stacked(labels, selected, onSelect)
    }
}

@Composable
private fun Segments(
    labels: List<String>,
    selected: Int,
    width: Dp,
    onSelect: (Int) -> Unit,
) = SingleChoiceSegmentedButtonRow(Modifier.width(width)) {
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
        ) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false) }
    }
}

@Composable
private fun Stacked(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) = Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    labels.forEachIndexed { index, label ->
        val chosen = index == selected
        Surface(
            selected = chosen,
            onClick = { onSelect(index) },
            modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton },
            shape = RoundedCornerShape(20.dp),
            color = if (chosen) Tokens.Primary else Color.Transparent,
            contentColor = if (chosen) Tokens.Ground else Tokens.LinkPressed,
            border = BorderStroke(1.dp, Tokens.Primary),
        ) {
            Text(
                label,
                Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

private val SEGMENT_PADDING = 40.dp
