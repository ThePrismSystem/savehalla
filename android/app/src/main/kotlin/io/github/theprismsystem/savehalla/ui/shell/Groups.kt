package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * The line over the group [name], which opens and closes it, with [title], [under] it, and then [end].
 * With [takesFocus] it asks for the focus once and says so with [onTaken].
 */
@Composable
internal fun GroupHeader(
    name: String,
    title: String,
    groups: GroupsState,
    takesFocus: Boolean = false,
    onTaken: () -> Unit = {},
    under: @Composable () -> Unit = {},
    end: @Composable RowScope.() -> Unit = {},
) {
    val current by rememberUpdatedState(groups)
    val requester = remember { FocusRequester() }
    // One that leaves the list while it has the focus tells nobody.
    DisposableEffect(name) { onDispose { current.onFocus(name, has = false) } }
    val open = groups.isOpen(name)
    val ring = groups.focused == name && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = LIST_ROW_HEIGHT)
            // Its games scroll under it.
            .background(if (groups.focused == name) Tokens.SurfaceHigh else Tokens.Ground)
            .topDivider()
            .focusRequester(requester)
            .onFocusChanged { current.onFocus(name, it.isFocused) }
            .then(if (ring) Modifier.border(BorderStroke(2.dp, Tokens.Link), RoundedCornerShape(6.dp)) else Modifier)
            // Unlike a clickable, this takes the focus from a gamepad while Android is in touch mode too.
            .focusable()
            .onKeyEvent { event ->
                (event.type == KeyEventType.KeyUp && event.key in CONFIRM_KEYS).also { if (it) current.toggle(name) }
            }.pointerInput(name) {
                detectTapGestures {
                    requester.requestFocus()
                    current.toggle(name)
                }
            }.opens(open) { current.toggle(name) }
            .padding(horizontal = LIST_ROW_PADDING, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(LIST_ROW_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Chevron(open, Tokens.Link)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = Tokens.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            under()
        }
        end()
    }
    if (takesFocus) {
        LaunchedEffect(Unit) {
            requester.requestFocus()
            onTaken()
        }
    }
}

internal val LIST_ROW_HEIGHT = 40.dp
internal val LIST_ROW_PADDING = 10.dp
internal val LIST_ROW_GAP = 12.dp
private val CHEVRON_SIZE = 12.dp

/** How far a game in a group is set in, so that its title starts under the group's. */
internal val GROUP_INDENT = CHEVRON_SIZE + LIST_ROW_GAP

/** Points right at a closed group and down at an open one. */
@Composable
internal fun Chevron(
    open: Boolean,
    color: Color,
) {
    val turn by animateFloatAsState(if (open) OPEN_DEGREES else 0f, label = "chevron")
    Canvas(Modifier.size(CHEVRON_SIZE).rotate(turn)) {
        val tip = Offset(size.width * TIP, size.height / 2)
        val arm = size.height * ARM
        val stroke = 1.8.dp.toPx()
        drawLine(color, tip, tip + Offset(-arm, -arm), stroke, StrokeCap.Round)
        drawLine(color, tip, tip + Offset(-arm, arm), stroke, StrokeCap.Round)
    }
}

private const val OPEN_DEGREES = 90f
private const val TIP = 0.66f
private const val ARM = 0.32f

/** Tells accessibility services that the line opens and closes what's under it, and whether it's open. */
internal fun Modifier.opens(
    open: Boolean,
    toggle: () -> Unit,
) = composed {
    val action = stringResource(if (open) R.string.group_hide else R.string.group_show)
    semantics(mergeDescendants = true) {
        role = Role.Button
        onClick(action) { true.also { toggle() } }
        if (open) collapse { true.also { toggle() } } else expand { true.also { toggle() } }
    }
}

/** What a group of games that no console is known for is called. */
@Composable
internal fun consoleTitle(name: String): String = name.ifEmpty { stringResource(R.string.group_other) }
