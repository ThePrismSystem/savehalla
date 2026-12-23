package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

const val LEGEND_TAG = "legend"

/** The face-button legend along the bottom, with an optional note at the right. */
@Composable
fun ButtonLegend(
    items: List<LegendItem>,
    note: String?,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .drawBehind { drawLine(Tokens.Divider, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
            .padding(vertical = 8.dp)
            .testTag(LEGEND_TAG),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = Tokens.Text, fontWeight = FontWeight.Bold)) { append(item.button) }
                    append(" ")
                    append(item.label)
                },
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
            )
        }
        // Takes the rest of the line, or a line of its own when it doesn't fit on one line beside the buttons.
        note?.let {
            val style = MaterialTheme.typography.bodySmall
            val width =
                with(LocalDensity.current) {
                    rememberTextMeasurer()
                        .measure(it, style)
                        .size.width
                        .toDp()
                }
            Text(
                it,
                Modifier.widthIn(min = width).weight(1f),
                style = style,
                color = Tokens.TextSecondary,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
        }
    }
}
