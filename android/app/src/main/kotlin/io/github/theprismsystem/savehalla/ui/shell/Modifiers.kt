package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** A 1 dp line under the content, as between list rows. */
fun Modifier.bottomDivider() =
    drawBehind { drawLine(Tokens.Divider, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }

/** A 1 dp line over the content, as over a group of rows. */
internal fun Modifier.topDivider() =
    drawBehind { drawLine(Tokens.Divider, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }

private val CONFIRM_KEYS = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter)

/** Runs [act] when the player lets go of a confirm key. */
internal fun Modifier.onConfirm(act: () -> Unit): Modifier =
    onKeyEvent { event ->
        (event.type == KeyEventType.KeyUp && event.key in CONFIRM_KEYS).also { if (it) act() }
    }

/** Whether something [focused] shows a ring: only while a D-pad or a keyboard is in use. */
@Composable
internal fun showsRing(focused: Boolean): Boolean =
    focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard

/**
 * Runs [act] for each fresh press of a button, before anything inside sees it. A held face button
 * repeats, and would answer the question its own press just opened, so its repeats do nothing.
 */
fun Modifier.onButtonPress(act: (Key) -> Boolean): Modifier =
    onPreviewKeyEvent { event ->
        when {
            event.type != KeyEventType.KeyDown -> false
            event.nativeKeyEvent.repeatCount > 0 -> event.key in FACE_BUTTONS
            else -> act(event.key)
        }
    }

private val FACE_BUTTONS = setOf(Key.ButtonA, Key.ButtonB, Key.ButtonX, Key.ButtonY)
