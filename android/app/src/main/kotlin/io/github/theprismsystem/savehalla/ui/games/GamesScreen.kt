package io.github.theprismsystem.savehalla.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.games.GameFilter
import io.github.theprismsystem.savehalla.core.games.GameRow
import io.github.theprismsystem.savehalla.core.games.byConsole
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.GROUP_INDENT
import io.github.theprismsystem.savehalla.ui.shell.GroupDetail
import io.github.theprismsystem.savehalla.ui.shell.GroupHeader
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.shell.consoleTitle
import io.github.theprismsystem.savehalla.ui.shell.focusRow
import io.github.theprismsystem.savehalla.ui.shell.rememberGroups
import io.github.theprismsystem.savehalla.ui.theme.Tokens

data class GamesUiState(
    val filter: GameFilter,
    val rows: List<GameRow>,
    /** The game ID read from each file, for "Matched by game ID". */
    val titleIds: Map<String, String>,
    /** Whether RomM's games have been read. Until then none is known to be missing from RomM. */
    val rommRead: Boolean = true,
)

data class GamesActions(
    val onFilter: (GameFilter) -> Unit = {},
    val onQuestion: (String) -> Unit = {},
    val onAddFolder: () -> Unit = {},
    /** Given the game file's path and the emulator's package, where one is known to have the save. */
    val onVersions: (String, String?) -> Unit = { _, _ -> },
)

@Composable
fun GamesScreen(
    state: GamesUiState,
    actions: GamesActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameFilter.entries.forEach { filter ->
                FilterChip(
                    selected = filter == state.filter,
                    onClick = { actions.onFilter(filter) },
                    label = { Text(stringResource(filterLabel(filter))) },
                    colors =
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Tokens.Selected,
                            selectedLabelColor = Tokens.Text,
                            labelColor = Tokens.TextSecondary,
                        ),
                )
            }
        }
        if (state.rows.isEmpty()) {
            Empty(state, actions.onAddFolder)
        } else {
            Games(state, actions, Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp))
            ButtonLegend(
                listOf(LegendItem("Y", stringResource(R.string.games_versions))),
                null,
                Modifier.padding(vertical = 6.dp),
            )
        }
    }
}

/** The games of each console. All are open while a filter shows only some games, or when there is one console. */
@Composable
private fun Games(
    state: GamesUiState,
    actions: GamesActions,
    modifier: Modifier,
) {
    val consoles = remember(state.rows) { state.rows.byConsole { it.console } }
    val showsAll = state.filter != GameFilter.ALL || consoles.size == 1
    // A group the player closed under one filter can hold the game they look for under another.
    key(state.filter) {
        val groups = rememberGroups(if (showsAll) consoles.map { it.first }.toSet() else emptySet())
        LazyColumn(modifier) {
            consoles.forEach { (name, rows) ->
                item(key = "console:$name") { GroupHeader(name, consoleTitle(name), detailOf(rows), groups) }
                if (groups.isOpen(name)) {
                    items(rows, key = { it.key }) { row -> GameItem(row, state.titleIds[row.path], actions) }
                }
            }
        }
    }
}

/** How many games a console has, and how many of them wait for the player. */
@Composable
private fun detailOf(rows: List<GameRow>): GroupDetail {
    val games = pluralStringResource(R.plurals.group_games, rows.size, rows.size)
    val asking = rows.count { it.match is MatchResult.Several }
    val missing = rows.count { it.match == MatchResult.NotInRomm }
    return when {
        asking > 0 ->
            GroupDetail(pluralStringResource(R.plurals.group_asking, asking, games, asking), Tokens.NeedsAnswer)
        missing > 0 -> GroupDetail(pluralStringResource(R.plurals.group_not_in_romm, missing, games, missing))
        else -> GroupDetail(games)
    }
}

private fun filterLabel(filter: GameFilter) =
    when (filter) {
        GameFilter.ALL -> R.string.games_filter_all
        GameFilter.NEEDS_ANSWER -> R.string.games_filter_needs_answer
        GameFilter.NOT_IN_ROMM -> R.string.games_filter_not_in_romm
    }

@Composable
private fun Empty(
    state: GamesUiState,
    onAddFolder: () -> Unit,
) {
    val filter = state.filter
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val text =
            when (filter) {
                GameFilter.ALL -> R.string.games_empty
                GameFilter.NEEDS_ANSWER -> R.string.games_empty_needs_answer
                GameFilter.NOT_IN_ROMM ->
                    if (state.rommRead) R.string.games_empty_not_in_romm else R.string.games_romm_not_read
            }
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)
        if (filter == GameFilter.ALL) Button(onAddFolder) { Text(stringResource(R.string.action_add_folder)) }
    }
}

@Composable
private fun GameItem(
    row: GameRow,
    titleId: String?,
    actions: GamesActions,
) {
    val interaction = remember { MutableInteractionSource() }
    val requester = remember { FocusRequester() }
    val focused by interaction.collectIsFocusedAsState()
    val ring = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val asks = row.match is MatchResult.Several
    val matched = row.match is MatchResult.Matched
    val activate =
        when {
            asks -> ({ actions.onQuestion(row.path) })
            matched -> ({ actions.onVersions(row.path, row.pkg) })
            else -> null
        }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .focusRow(requester, interaction, activate)
            .onKeyEvent { event ->
                (matched && event.type == KeyEventType.KeyUp && event.key == Key.ButtonY).also {
                    if (it) actions.onVersions(row.path, row.pkg)
                }
            }.bottomDivider()
            .then(if (ring) Modifier.border(BorderStroke(2.dp, Tokens.Link), RoundedCornerShape(8.dp)) else Modifier)
            .padding(start = 10.dp + GROUP_INDENT, top = 6.dp, end = 10.dp, bottom = 6.dp),
    ) {
        Text(
            row.title,
            style = MaterialTheme.typography.bodyLarge,
            color = Tokens.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val app = if (row.sharesSave) stringResource(R.string.games_same_save, row.group) else row.group
        listOfNotNull(app, matchLine(row.match, titleId)).joinToString(" · ").let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = if (asks) Tokens.NeedsAnswer else Tokens.TextSecondary,
            )
        }
        Notes(row)
    }
}

/** What stands in the way of the game's saves, or of the game itself going to RomM. */
@Composable
private fun Notes(row: GameRow) {
    val text =
        when (val note = row.upload) {
            UploadNote.WaitingForScan -> stringResource(R.string.upload_waiting_for_scan, row.title)
            is UploadNote.NoPlatform -> stringResource(R.string.upload_no_platform, note.platform, row.title)
            is UploadNote.Failed ->
                stringResource(
                    if (note.again) R.string.upload_failed_again else R.string.upload_failed,
                    row.title,
                    note.reason,
                )
            null -> null
        }
    val leftOut =
        when (row.leftOut) {
            LeftOut.NO_ID -> stringResource(R.string.games_no_id)
            LeftOut.HISTORY_UNREADABLE -> stringResource(R.string.games_history_unreadable)
            LeftOut.NO_CORE_INFO -> stringResource(R.string.games_no_core_info)
            LeftOut.SHARED_FOLDER -> stringResource(R.string.games_shared_folder)
            null -> null
        }
    val notes = listOfNotNull(leftOut, stringResource(R.string.games_no_core).takeIf { row.noCore }, text)
    notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Tokens.TextSecondary) }
}

@Composable
private fun matchLine(
    match: MatchResult?,
    titleId: String?,
): String? =
    when (match) {
        is MatchResult.Matched ->
            when (match.by) {
                MatchedBy.HASH -> stringResource(R.string.game_matched_by_file)
                MatchedBy.ID -> stringResource(R.string.game_matched_by_id, match.rom.titleId ?: titleId.orEmpty())
                MatchedBy.ANSWER -> stringResource(R.string.game_matched_by_answer)
                MatchedBy.TITLE -> stringResource(R.string.game_matched_by_title)
            }
        is MatchResult.Several ->
            pluralStringResource(
                R.plurals.row_which_game,
                match.candidates.size,
                match.candidates.size,
            )
        MatchResult.NotInRomm -> stringResource(R.string.game_not_in_romm_detail)
        null -> null
    }
