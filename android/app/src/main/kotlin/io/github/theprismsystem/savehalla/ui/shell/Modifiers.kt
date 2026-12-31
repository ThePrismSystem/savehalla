package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** A 1 dp line under the content, as between list rows. */
fun Modifier.bottomDivider() =
    drawBehind { drawLine(Tokens.Divider, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }

/** A 1 dp line over the content, as over a group of rows. */
internal fun Modifier.topDivider() =
    drawBehind { drawLine(Tokens.Divider, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }

internal val CONFIRM_KEYS = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter)

/**
 * A list row with one focus target, so the D-pad can walk every row. A tap or a confirm key runs
 * [onActivate] when there is one, and the row's text reads as one item.
 */
fun Modifier.focusRow(
    requester: FocusRequester,
    interaction: MutableInteractionSource,
    onActivate: (() -> Unit)?,
): Modifier =
    focusRequester(requester)
        .focusable(interactionSource = interaction)
        .onKeyEvent { event ->
            (onActivate != null && event.type == KeyEventType.KeyUp && event.key in CONFIRM_KEYS).also {
                if (it) onActivate?.invoke()
            }
        }.pointerInput(onActivate) {
            detectTapGestures {
                requester.requestFocus()
                onActivate?.invoke()
            }
        }.semantics(mergeDescendants = true) {
            if (onActivate != null) {
                role = Role.Button
                onClick { true.also { onActivate() } }
            }
        }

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
