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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * A handheld for this device and a cloud for RomM, joined by an arrow. One that holds the latest save is filled.
 * The arrow is dashed until RomM has it. The row's text says the same in words, so this stays out of
 * accessibility services.
 */
@Composable
fun SlotMeter(
    device: SlotState,
    romm: SlotState,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.width(METER_WIDTH).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark(HANDHELD, HANDHELD_PARTS, device)
        Arrow(romm)
        Mark(CLOUD, null, romm)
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

internal val METER_WIDTH = 72.dp

private const val LARGE_SCALE = 2.5f

/** The size of the grid the marks are drawn on, that of the app's icons. */
private const val GRID = 24f
private const val LINE = 1.8f
private const val DASH = 3f
private const val DASH_GAP = 2.6f
private const val FILL_ALPHA = 0.35f

private val HANDHELD = path("M5,6.5h14a3,3 0,0 1,3 3v5a3,3 0,0 1,-3 3h-14a3,3 0,0 1,-3 -3v-5a3,3 0,0 1,3 -3z")

/** The edges of the screen, a direction pad's middle and a button. */
private val HANDHELD_PARTS = path("M8,6.8v10.4M16,6.8v10.4M5,12h0.01M19,12h0.01")
private val CLOUD =
    path("M7,18.5a4.25,4.25 0,0 1,-0.6 -8.46a5.8,5.8 0,0 1,11.2 1a3.8,3.8 0,0 1,-0.6 7.46z")

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

private fun colorOf(state: SlotState): Color =
    when (state) {
        SlotState.FILLED, SlotState.WAITING -> Tokens.Link
        SlotState.EMPTY, SlotState.QUIET -> Tokens.EmptySlot
        SlotState.ERROR -> Tokens.Error
        SlotState.NEEDS_ANSWER -> Tokens.NeedsAnswer
    }

@Composable
private fun Mark(
    outline: Path,
    parts: Path?,
    state: SlotState,
) {
    Canvas(Modifier.size(22.dp)) {
        val color = colorOf(state)
        val dashes = PathEffect.dashPathEffect(floatArrayOf(DASH, DASH_GAP)).takeIf { state in DASHED }
        scale(size.width / GRID, pivot = Offset.Zero) {
            if (state == SlotState.FILLED) drawPath(outline, Tokens.Primary, alpha = FILL_ALPHA)
            val cap = if (dashes == null) StrokeCap.Round else StrokeCap.Butt
            drawPath(outline, color, style = Stroke(LINE, cap = cap, join = StrokeJoin.Round, pathEffect = dashes))
            parts?.let { drawPath(it, color, style = Stroke(LINE, cap = StrokeCap.Round)) }
        }
    }
}

private val DASHED = setOf(SlotState.EMPTY, SlotState.NEEDS_ANSWER)

@Composable
private fun Arrow(romm: SlotState) {
    Canvas(Modifier.size(16.dp, 12.dp)) {
        val width = 1.6.dp.toPx()
        val start = Offset(1.dp.toPx(), size.height / 2)
        val tip = Offset(size.width - 1.dp.toPx(), size.height / 2)
        if (romm == SlotState.FILLED) {
            val head = 3.dp.toPx()
            drawLine(Tokens.Link, start, tip, width, StrokeCap.Round)
            drawLine(Tokens.Link, tip, tip + Offset(-head, -head), width, StrokeCap.Round)
            drawLine(Tokens.Link, tip, tip + Offset(-head, head), width, StrokeCap.Round)
        } else {
            val color = if (romm == SlotState.EMPTY || romm == SlotState.WAITING) Tokens.EmptySlot else colorOf(romm)
            val dashes = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
            drawLine(color, start, tip, width, pathEffect = dashes)
        }
    }
}
