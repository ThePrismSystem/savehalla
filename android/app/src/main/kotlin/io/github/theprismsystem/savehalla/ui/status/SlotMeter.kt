package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * Two memory card slots joined by an arrow. The arrow points to RomM once RomM holds the copy;
 * until then the line is dashed. The row's text says the same in words, so this stays out of
 * accessibility services.
 */
@Composable
fun SlotMeter(
    device: SlotState,
    romm: SlotState,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.width(120.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Slot(device)
        Arrow(romm)
        Slot(romm)
    }
}

/** The meter drawn [scale] times larger, for a screen with room to spare. */
@Composable
fun LargeSlotMeter(
    device: SlotState,
    romm: SlotState,
    modifier: Modifier = Modifier,
    scale: Float = LARGE_SCALE,
) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) {
        SlotMeter(device, romm, modifier)
    }
}

private const val LARGE_SCALE = 2.5f

private fun colorOf(state: SlotState): Color =
    when (state) {
        SlotState.FILLED, SlotState.WAITING -> Tokens.Primary
        SlotState.EMPTY -> Tokens.EmptySlot
        SlotState.ERROR -> Tokens.Error
        SlotState.NEEDS_ANSWER -> Tokens.NeedsAnswer
    }

@Composable
private fun Slot(state: SlotState) {
    Canvas(Modifier.size(26.dp, 18.dp)) {
        val radius = CornerRadius(3.dp.toPx())
        val color = colorOf(state)
        if (state == SlotState.FILLED) {
            drawRoundRect(color, cornerRadius = radius)
        } else {
            val width = 1.5.dp.toPx()
            val dashed = state == SlotState.EMPTY || state == SlotState.NEEDS_ANSWER
            drawRoundRect(
                color,
                topLeft = Offset(width / 2, width / 2),
                size = Size(size.width - width, size.height - width),
                cornerRadius = radius,
                style = Stroke(width, pathEffect = if (dashed) dashes() else null),
            )
        }
    }
}

@Composable
private fun Arrow(romm: SlotState) {
    Canvas(Modifier.size(22.dp, 12.dp)) {
        val width = 1.6.dp.toPx()
        val y = size.height / 2
        if (romm == SlotState.FILLED) {
            val head = 3.dp.toPx()
            drawLine(Tokens.Link, Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), width, StrokeCap.Round)
            drawLine(
                Tokens.Link,
                Offset(size.width - 2.dp.toPx(), y),
                Offset(size.width - 2.dp.toPx() - head, y - head),
                width,
                StrokeCap.Round,
            )
        } else {
            val color = if (romm == SlotState.EMPTY || romm == SlotState.WAITING) Tokens.EmptySlot else colorOf(romm)
            drawLine(color, Offset(2.dp.toPx(), y), Offset(size.width - 2.dp.toPx(), y), width, pathEffect = dashes())
        }
    }
}

private fun DrawScope.dashes() = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
