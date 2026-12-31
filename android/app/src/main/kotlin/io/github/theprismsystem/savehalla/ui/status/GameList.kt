package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.ConsoleGroup
import io.github.theprismsystem.savehalla.core.status.GroupState
import io.github.theprismsystem.savehalla.core.status.StatusList
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.shell.GROUP_INDENT
import io.github.theprismsystem.savehalla.ui.shell.GroupHeader
import io.github.theprismsystem.savehalla.ui.shell.GroupsState
import io.github.theprismsystem.savehalla.ui.shell.LIST_ROW_HEIGHT
import io.github.theprismsystem.savehalla.ui.shell.LIST_ROW_PADDING
import io.github.theprismsystem.savehalla.ui.shell.consoleTitle
import io.github.theprismsystem.savehalla.ui.shell.onButtonPress
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Keeps a line that gets the focus clear of the console's line, which stays over its games. */
@OptIn(ExperimentalFoundationApi::class)
private class UnderHeader(
    private val header: Float,
) : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float =
        when {
            offset < header -> offset - header
            offset + size > containerSize -> offset + size - containerSize
            else -> 0f
        }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GameList(
    state: StatusUiState,
    shown: StatusList,
    /** Said in place of the games when there are none. */
    empty: String?,
    lines: ListLines,
    selected: StatusRow?,
    select: (StatusRow) -> Unit,
    actions: StatusActions,
    modifier: Modifier,
) {
    val current by rememberUpdatedState(lines)
    val list = rememberLazyListState()
    // Once per visit: another game that becomes the first row later doesn't take the focus.
    // Nor does the first result of a search that the screen opened with.
    var focused by remember { mutableStateOf(shown.isEmpty && state.needs.size + state.games.size > 0) }
    val first = remember(shown.isEmpty) { firstLine(shown, lines.consoles, selected) }
    AsksInView(
        shown.asking.isNotEmpty(),
    ) { list.animateScrollToItem(if (lines.problems.open) lines.problems.items else 0) }
    LaunchedEffect(lines.jumpTo) { current.jumpTo?.let { list.scrollToItem(current.placeOf(it)) } }
    val header = with(LocalDensity.current) { LIST_ROW_HEIGHT.toPx() }
    val spec = remember(header) { UnderHeader(header) }
    BoxWithConstraints(modifier) {
        val columns = columnsFor(maxWidth)
        val row = @Composable { game: StatusRow, indent: Dp ->
            val takesFocus = !focused && game.key == first
            GameRow(game, state.nowMs, columns, indent, game.key == selected?.key, takesFocus, {
                focused = true
            }, current, select, actions.onOpen)
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            LazyColumn(
                Modifier.fillMaxWidth().onButtonPress { current.press(it, actions.onOpen) },
                list,
            ) {
                problems(lines.problems)
                empty?.let {
                    item(
                        key = "empty",
                    ) { Empty(it, state.needs.isEmpty() && state.games.isEmpty(), actions) }
                }
                section(R.string.status_needs_header, shown.asking, state.onThor, true, row)
                section(R.string.status_failed_header, shown.failed, state.onThor, shown.asking.isEmpty(), row)
                val above = shown.asking.isNotEmpty() || shown.failed.isNotEmpty()
                section(R.string.status_recent_header, shown.recent, state.onThor, !above, row)
                val heading = @Composable { company: String, first: Boolean ->
                    SectionHeader(company, state.onThor, first && !above)
                }
                consoles(shown.consoles, lines.consoles, heading, row) { group ->
                    val takesFocus = lines.jumpTo == group.name || (!focused && "console:${group.name}" == first)
                    ConsoleLine(group, lines.consoles, columns, takesFocus) {
                        focused = true
                        current.jumpTo = null
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.consoles(
    groups: List<ConsoleGroup>,
    open: GroupsState,
    heading: @Composable (String, Boolean) -> Unit,
    row: @Composable (StatusRow, Dp) -> Unit,
    line: @Composable (ConsoleGroup) -> Unit,
) = groups.forEachIndexed { index, group ->
    group.heading?.let {
        item(key = "heading:$it") {
            val company = it.ifEmpty { stringResource(R.string.group_other_consoles) }
            heading(company, index == 0)
        }
    }
    stickyHeader(key = "console:${group.name}") { line(group) }
    if (open.isOpen(group.name)) items(group.rows, { "game:${it.key}" }) { row(it, GROUP_INDENT) }
}

/** The line that gets the focus when the screen opens: the game chosen before, or else the first one. */
private fun firstLine(
    shown: StatusList,
    consoles: GroupsState,
    selected: StatusRow?,
): String? {
    val above = shown.asking + shown.failed + shown.recent
    val rows = above + shown.consoles.filter { consoles.isOpen(it.name) }.flatMap { it.rows }
    return rows.firstOrNull { it.key == selected?.key }?.key
        ?: above.firstOrNull()?.key
        ?: shown.consoles.firstOrNull()?.let { "console:${it.name}" }
}

/** The questions come in above the rows on screen, where the player wouldn't see them. */
@Composable
private fun AsksInView(
    asks: Boolean,
    scroll: suspend () -> Unit,
) {
    var asked by remember { mutableStateOf(asks) }
    LaunchedEffect(asks) {
        if (asks && !asked) scroll()
        asked = asks
    }
}

@Composable
private fun Empty(
    text: String,
    offersFolder: Boolean,
    actions: StatusActions,
) = Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)
    if (offersFolder) {
        val requester = remember { FocusRequester() }
        Button(actions.onAddFolder, Modifier.focusRequester(requester)) {
            Text(stringResource(R.string.action_add_folder))
        }
        // Else the search has the first focus, and its keyboard takes the buttons.
        LaunchedEffect(Unit) { requester.requestFocus() }
    }
}

@Composable
private fun ConsoleLine(
    group: ConsoleGroup,
    consoles: GroupsState,
    columns: Columns?,
    takesFocus: Boolean,
    onTaken: () -> Unit,
) {
    val (device, romm) = slotsOf(group.state.kind)
    val games = pluralStringResource(R.plurals.group_games, group.state.games, group.state.games)
    val state = detailOf(group.state)
    val color = colorOf(group.state.kind)
    val under = @Composable { SecondLine(columns, games, state, color) }
    GroupHeader(group.name, consoleTitle(group.name), consoles, takesFocus, onTaken, under) {
        Cells(columns, games, state, color)
        SlotMeter(device, romm)
    }
}

/** What stands out about the saves of a console. */
@Composable
private fun detailOf(state: GroupState): String {
    val (text, count) =
        when {
            state.asking > 0 -> R.plurals.group_asking to state.asking
            state.failed > 0 -> R.plurals.group_failed to state.failed
            state.underWay > 0 -> R.plurals.group_under_way to state.underWay
            state.notBackedUp > 0 -> R.plurals.group_not_backed_up to state.notBackedUp
            else -> return stringResource(R.string.group_in_romm)
        }
    return pluralStringResource(text, count, count)
}

private fun LazyListScope.section(
    title: Int,
    rows: List<StatusRow>,
    onThor: Boolean,
    first: Boolean,
    row: @Composable (StatusRow, Dp) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = "section:$title") { SectionHeader(stringResource(title), onThor, first) }
    items(rows, { "game:${it.key}" }) { row(it, 0.dp) }
}

/** The [first] one also says what the marks at the end of the rows are for. */
@Composable
private fun SectionHeader(
    title: String,
    onThor: Boolean,
    first: Boolean,
) = Row(Modifier.fillMaxWidth().padding(start = LIST_ROW_PADDING, top = 12.dp, end = LIST_ROW_PADDING, bottom = 4.dp)) {
    val style = MaterialTheme.typography.labelMedium
    Text(title, Modifier.weight(1f), style = style, color = Tokens.TextSecondary)
    if (first) {
        val device = stringResource(if (onThor) R.string.this_thor else R.string.this_device)
        Text(stringResource(R.string.status_col_slots, device), style = style, color = Tokens.TextSecondary)
    }
}
