package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.CONFIRM_KEYS
import io.github.theprismsystem.savehalla.ui.shell.Chevron
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.shell.opens
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The emulators' problems at the top of the Status list, which the player opens and closes. */
internal class ProblemsState(
    val texts: List<String>,
    opened: MutableState<Boolean>,
    focus: MutableState<Int?>,
) {
    var open by opened
        private set

    /** The line that has the focus: 0 for the header, then the problems. Null while a game or nothing has it. */
    var focused by focus
        private set

    /** How many items the list has for them. */
    val items: Int get() = if (texts.isEmpty()) 0 else 1 + if (open) texts.size else 0

    fun toggle() {
        open = !open
    }

    fun onFocus(
        line: Int,
        has: Boolean,
    ) {
        if (has) {
            focused = line
        } else if (focused == line) {
            focused = null
        }
    }
}

/** One problem shows at once. More of them would push the games off the screen, so they start closed. */
@Composable
internal fun rememberProblems(texts: List<String>): ProblemsState {
    val open = rememberSaveable(texts) { mutableStateOf(texts.size == 1) }
    // The header keeps the focus when the problems change, and hears nothing of it.
    val focused = remember { mutableStateOf<Int?>(null) }
    return remember(texts, open) { ProblemsState(texts, open, focused) }
}

internal fun LazyListScope.problems(state: ProblemsState) {
    if (state.texts.isEmpty()) return
    item(key = "problems") { ProblemsHeader(state) }
    if (state.open) {
        items(state.texts.size, key = { "problem:$it" }) { index ->
            LeavesFocus(state, index + 1)
            // Takes the focus, so the D-pad scrolls through the texts too.
            Text(
                state.texts[index],
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state.onFocus(index + 1, it.isFocused) }
                    .ring(state.focused == index + 1)
                    .focusable()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.Error,
            )
        }
    }
}

@Composable
private fun ProblemsHeader(state: ProblemsState) {
    LeavesFocus(state, 0)
    val requester = remember { FocusRequester() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (state.focused == 0) Modifier.background(Tokens.SurfaceHigh) else Modifier)
            .bottomDivider()
            .focusRequester(requester)
            .onFocusChanged { state.onFocus(0, it.isFocused) }
            .ring(state.focused == 0)
            // Unlike a clickable, this takes the focus from a gamepad while Android is in touch mode too.
            .focusable()
            .onKeyEvent { event ->
                (event.type == KeyEventType.KeyUp && event.key in CONFIRM_KEYS).also { if (it) state.toggle() }
            }.pointerInput(state) {
                detectTapGestures {
                    requester.requestFocus()
                    state.toggle()
                }
            }.opens(state.open, state::toggle)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Chevron(state.open, Tokens.Error)
        Text(
            pluralStringResource(R.plurals.status_problems, state.texts.size, state.texts.size),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = Tokens.Error,
        )
    }
}

/** A line that leaves the list while it has the focus tells nobody. */
@Composable
private fun LeavesFocus(
    state: ProblemsState,
    line: Int,
) {
    val current by rememberUpdatedState(state)
    DisposableEffect(line) { onDispose { current.onFocus(line, has = false) } }
}

@Composable
private fun Modifier.ring(focused: Boolean): Modifier =
    if (focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard) {
        border(BorderStroke(2.dp, Tokens.Link), RoundedCornerShape(8.dp))
    } else {
        this
    }
