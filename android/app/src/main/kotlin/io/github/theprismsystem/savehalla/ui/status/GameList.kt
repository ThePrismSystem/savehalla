package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.GroupState
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.byConsole
import io.github.theprismsystem.savehalla.ui.shell.CONFIRM_KEYS
import io.github.theprismsystem.savehalla.ui.shell.GROUP_INDENT
import io.github.theprismsystem.savehalla.ui.shell.GroupDetail
import io.github.theprismsystem.savehalla.ui.shell.GroupHeader
import io.github.theprismsystem.savehalla.ui.shell.GroupsState
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.shell.consoleTitle
import io.github.theprismsystem.savehalla.ui.shell.rememberGroups
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** The rest is in the focus panel. */
private const val PROBLEM_LINES = 3

@Composable
internal fun GameList(
    state: StatusUiState,
    lines: ListLines,
    selected: StatusRow?,
    select: (StatusRow) -> Unit,
    actions: StatusActions,
    modifier: Modifier,
    footer: (@Composable () -> Unit)? = null,
) {
    val problems = lines.problems
    val consoles = remember(state.recent) { state.recent.byConsole() }
    val firstConsole = consoles.firstOrNull()?.first
    // The newest game, unless the player closed its console. The console's line gets the focus then.
    val opensOnGame = state.needs.isNotEmpty() || firstConsole == null || lines.consoles.isOpen(firstConsole)
    val firstKey = (state.needs.firstOrNull() ?: consoles.firstOrNull()?.second?.first())?.key
    // Once per visit: another game that becomes the first row later doesn't take the focus.
    var focused by remember { mutableStateOf(false) }
    val device = stringResource(if (state.onThor) R.string.this_thor else R.string.this_device)
    val row = @Composable { game: StatusRow, indent: Dp ->
        GameRow(game, state.nowMs, indent, game == selected, game.key == firstKey && !focused, {
            focused = true
        }, select, actions.onOpen)
    }
    val list = rememberLazyListState()
    val asks = state.needs.isNotEmpty()
    var asked by remember { mutableStateOf(asks) }
    LaunchedEffect(asks) {
        // The questions come in above the rows on screen, where the player wouldn't see them.
        if (asks && !asked) list.animateScrollToItem(if (problems.open) problems.items else 0)
        asked = asks
    }
    LazyColumn(modifier, list) {
        problems(problems)
        section(R.string.status_needs_header, device, state.needs, "needs", row)
        if (consoles.isNotEmpty()) item(key = "consoles") { SectionHeader(R.string.status_consoles_header, device) }
        consoles.forEachIndexed { index, (name, rows) ->
            item(key = "console:$name") {
                val takesFocus = index == 0 && !opensOnGame && !focused
                val asking = state.needs.count { it.console == name }
                val group = remember(rows, asking) { GroupState.of(rows, asking) }
                val (local, romm) = slotsOf(group.kind)
                GroupHeader(
                    name,
                    consoleTitle(name),
                    detailOf(group),
                    lines.consoles,
                    takesFocus,
                    { focused = true },
                ) { SlotMeter(local, romm) }
            }
            if (lines.consoles.isOpen(name)) items(rows, key = { "recent:${it.key}" }) { row(it, GROUP_INDENT) }
        }
        footer?.let { item { it() } }
    }
}

/** What the player can open and close in the list: the emulators' problems and the games of each console. */
internal class ListLines(
    val problems: ProblemsState,
    val consoles: GroupsState,
)

/** The first console opens by itself, and so does each one with a failed save. */
@Composable
internal fun rememberLines(state: StatusUiState): ListLines {
    val open =
        remember(state.recent) {
            val consoles = state.recent.byConsole()
            consoles
                .filterIndexed { index, (_, rows) -> index == 0 || rows.any { it.kind == RowKind.FAILED } }
                .map { it.first }
                .toSet()
        }
    return ListLines(rememberProblems(state.failures), rememberGroups(open))
}

/** How many saves a console has, and what stands out about them. */
@Composable
private fun detailOf(state: GroupState): GroupDetail {
    val saves = pluralStringResource(R.plurals.group_saves, state.saves, state.saves)
    val (text, count) =
        when {
            state.asking > 0 -> R.plurals.group_asking to state.asking
            state.failed > 0 -> R.plurals.group_failed to state.failed
            state.underWay > 0 -> R.plurals.group_under_way to state.underWay
            state.notInRomm > 0 -> R.plurals.group_not_in_romm to state.notInRomm
            else -> return GroupDetail(stringResource(R.string.group_in_romm, saves))
        }
    val color =
        when (state.kind) {
            RowKind.CONFLICT -> Tokens.NeedsAnswer
            RowKind.FAILED -> Tokens.Error
            else -> Tokens.TextSecondary
        }
    return GroupDetail(pluralStringResource(text, count, saves, count), color)
}

private fun LazyListScope.section(
    header: Int,
    device: String,
    rows: List<StatusRow>,
    key: String,
    row: @Composable (StatusRow, Dp) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = "$key-header") { SectionHeader(header, device) }
    items(rows, key = { "$key:${it.key}" }) { row(it, 0.dp) }
}

@Composable
private fun SectionHeader(
    title: Int,
    device: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(title),
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelSmall,
            color = Tokens.TextSecondary,
        )
        Text(
            stringResource(R.string.status_col_slots, device),
            Modifier.width(120.dp),
            style = MaterialTheme.typography.labelSmall,
            color = Tokens.TextSecondary,
            maxLines = 1,
        )
    }
}

/**
 * One focus target per row: D-pad focus selects it, a tap selects it and a second tap opens it,
 * as the confirm keys do. The focus ring shows only while a D-pad or keyboard is in use.
 */
@Composable
private fun GameRow(
    row: StatusRow,
    now: Long,
    indent: Dp,
    selected: Boolean,
    takesFocus: Boolean,
    onTaken: () -> Unit,
    select: (StatusRow) -> Unit,
    onOpen: (StatusRow) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val requester = remember { FocusRequester() }
    val focused by interaction.collectIsFocusedAsState()
    val ring = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val shape = RoundedCornerShape(8.dp)
    val (device, romm) = slotsOf(row.kind)
    val tap = {
        if (selected) onOpen(row) else select(row)
        requester.requestFocus()
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused) select(row) }
            .focusable(interactionSource = interaction)
            .onKeyEvent { event ->
                (event.type == KeyEventType.KeyUp && event.key in CONFIRM_KEYS).also { if (it) onOpen(row) }
            }.pointerInput(row.path, selected) { detectTapGestures { tap() } }
            .semantics(mergeDescendants = true) {
                needsAnswer = row.kind.asks
                role = Role.Button
                onClick { true.also { tap() } }
            }.then(if (selected) Modifier.background(Tokens.SurfaceHigh, shape) else Modifier.bottomDivider())
            .then(if (ring) Modifier.border(BorderStroke(2.dp, Tokens.Link), shape) else Modifier)
            .padding(start = 10.dp + indent, top = 6.dp, end = 10.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowTexts(row, now, Modifier.weight(1f))
        SlotMeter(device, romm)
    }
    if (takesFocus) {
        LaunchedEffect(Unit) {
            requester.requestFocus()
            onTaken()
        }
    }
}

@Composable
private fun RowTexts(
    row: StatusRow,
    now: Long,
    modifier: Modifier,
) {
    Column(modifier) {
        Text(
            row.title,
            style = MaterialTheme.typography.bodyLarge,
            color = Tokens.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            rowLine(row, now),
            style = MaterialTheme.typography.bodySmall,
            color =
                when (row.kind) {
                    RowKind.WHICH_GAME, RowKind.CONFLICT -> Tokens.NeedsAnswer
                    RowKind.FAILED -> Tokens.Error
                    else -> Tokens.TextSecondary
                },
        )
        row.problem?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
                maxLines = PROBLEM_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun rowLine(
    row: StatusRow,
    now: Long,
): String =
    when (row.kind) {
        RowKind.WHICH_GAME -> pluralStringResource(R.plurals.row_which_game, row.candidates, row.candidates)
        RowKind.UPLOADED ->
            stringResource(
                R.string.row_uploaded,
                row.emulator,
                row.atMs?.let { time(it, now) }.orEmpty(),
            )
        RowKind.UPLOADING, RowKind.WAITING, RowKind.QUEUED -> stringResource(underWay(row.kind), row.emulator)
        RowKind.FAILED -> stringResource(R.string.row_failed, row.emulator, time(row.retryAtMs ?: now, now))
        RowKind.NOT_IN_ROMM -> stringResource(R.string.row_not_in_romm, row.emulator)
        RowKind.DOWNLOADED ->
            stringResource(R.string.row_downloaded, row.emulator, row.atMs?.let { time(it, now) }.orEmpty())
        RowKind.CONFLICT ->
            row.slot?.let { stringResource(R.string.row_state_conflict, row.emulator, it) }
                ?: stringResource(R.string.row_conflict, row.emulator)
    }

private fun underWay(kind: RowKind) =
    when (kind) {
        RowKind.UPLOADING -> R.string.row_uploading
        RowKind.WAITING -> R.string.row_waiting
        else -> R.string.row_queued
    }
