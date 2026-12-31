package io.github.theprismsystem.savehalla.ui.status

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.shell.onButtonPress

/** The buttons of a gamepad: those of the panel first, then X and Y. */
@Composable
internal fun Modifier.gamepad(
    state: StatusUiState,
    selected: StatusRow?,
    actions: StatusActions,
): Modifier {
    val keys = actions.panel.keys
    val act = { key: Key ->
        when (key) {
            Key.ButtonX -> state.needs.isNotEmpty().also { if (it) actions.onAnswerNext() }
            Key.ButtonY -> selected?.takeIf(::canUpload)?.let(actions.onUploadNow) != null
            else -> false
        }
    }
    ButtonsFromAnywhere { key, down, repeats ->
        keys.press(key, down, selected, repeats) || (down && !repeats && key == Key.ButtonX && act(key))
    }
    return onPreviewKeyEvent { event ->
        val down = event.type == KeyEventType.KeyDown
        keys.press(event.key, down, selected, event.nativeKeyEvent.repeatCount > 0)
    }.onButtonPress(act)
}

/** Takes the focus while a page is [open] and nothing here has it, else a direction would go to the list. */
@Composable
internal fun Modifier.focusedWhile(open: Boolean): Modifier {
    val focus = remember { FocusRequester() }
    var within by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (open && !within) focus.requestFocus() }
    return focusRequester(focus)
        .onFocusChanged { within = it.hasFocus }
        .focusProperties { canFocus = open }
        .focusable()
}

/** The buttons work also while no row has the focus, as after a tap on the navigation rail or the second screen. */
@Composable
private fun ButtonsFromAnywhere(press: (Key, Boolean, Boolean) -> Boolean) {
    val view = LocalView.current
    val current by rememberUpdatedState(press)
    DisposableEffect(view) {
        val listener =
            ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
                current(Key(event.keyCode), event.action == KeyEvent.ACTION_DOWN, event.repeatCount > 0)
            }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
}
