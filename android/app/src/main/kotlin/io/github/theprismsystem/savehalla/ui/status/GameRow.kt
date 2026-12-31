package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.shell.CONFIRM_KEYS
import io.github.theprismsystem.savehalla.ui.shell.LIST_ROW_GAP
import io.github.theprismsystem.savehalla.ui.shell.LIST_ROW_HEIGHT
import io.github.theprismsystem.savehalla.ui.shell.LIST_ROW_PADDING
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * One focus target per row: D-pad focus selects it, a tap selects it and a second tap opens it,
 * as the confirm keys do. The focus ring shows only while a D-pad or keyboard is in use.
 */
@Composable
internal fun GameRow(
    row: StatusRow,
    now: Long,
    columns: Columns?,
    indent: Dp,
    selected: Boolean,
    takesFocus: Boolean,
    onTaken: () -> Unit,
    lines: ListLines,
    select: (StatusRow) -> Unit,
    onOpen: (StatusRow) -> Unit,
) {
    val state = shortState(row, now)
    val color = colorOf(row.kind)
    val requester = remember { FocusRequester() }
    val ring = lines.row?.key == row.key && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val shape = RoundedCornerShape(6.dp)
    val (device, romm) = slotsOf(row.kind)
    // One that leaves the list while it has the focus tells nobody.
    val current by rememberUpdatedState(lines)
    DisposableEffect(row.key) { onDispose { current.onFocus(row, has = false) } }
    val tap = {
        if (selected) onOpen(row) else select(row)
        requester.requestFocus()
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = LIST_ROW_HEIGHT)
            .focusRequester(requester)
            .onFocusChanged {
                lines.onFocus(row, it.isFocused)
                if (it.isFocused) select(row)
            }.focusable()
            .onKeyEvent { event ->
                (event.type == KeyEventType.KeyUp && event.key in CONFIRM_KEYS).also { if (it) onOpen(row) }
            }.pointerInput(row, selected) { detectTapGestures { tap() } }
            .semantics(mergeDescendants = true) {
                needsAnswer = row.kind.asks
                role = Role.Button
                onClick { true.also { tap() } }
            }.then(if (selected) Modifier.background(Tokens.SurfaceHigh, shape) else Modifier)
            .then(if (ring) Modifier.border(BorderStroke(2.dp, Tokens.Link), shape) else Modifier)
            .padding(start = LIST_ROW_PADDING + indent, top = 4.dp, end = LIST_ROW_PADDING, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(LIST_ROW_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                row.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Normal,
                color = if (row.kind.notBackedUp) Tokens.TextSecondary else Tokens.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SecondLine(columns, row.emulator, state, color)
        }
        Cells(columns, row.emulator, state, color)
        SlotMeter(device, romm)
    }
    if (takesFocus) {
        LaunchedEffect(Unit) {
            requester.requestFocus()
            onTaken()
        }
    }
}
