package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private const val SCROLL_DP = 120

/** A confirms and B goes back, wherever the focus is. Up and down on the D-pad or the left stick scroll. */
@Composable
internal fun Modifier.pageKeys(
    scroll: ScrollableState,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { SCROLL_DP.dp.toPx() }
    val steps = mapOf(Key.DirectionUp to -step, Key.DirectionDown to step)
    return onPreviewKeyEvent { event ->
        val down = event.type == KeyEventType.KeyDown
        // Held down, A would confirm again and again.
        val pressed = down && event.nativeKeyEvent.repeatCount == 0
        when (event.key) {
            Key.ButtonA -> true.also { if (pressed) onConfirm() }
            Key.ButtonB -> true.also { if (pressed) onBack() }
            in steps -> true.also { if (down) scope.launch { scroll.scrollBy(steps.getValue(event.key)) } }
            else -> false
        }
    }
}
