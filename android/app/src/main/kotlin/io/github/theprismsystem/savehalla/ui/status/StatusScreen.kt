package io.github.theprismsystem.savehalla.ui.status

import androidx.activity.compose.BackHandler
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.status.GameDetails
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusFilter
import io.github.theprismsystem.savehalla.core.status.StatusList
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.text
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import io.github.theprismsystem.savehalla.work.offersStartFile

data class StatusUiState(
    val summary: Summary,
    val needs: List<StatusRow>,
    /** Every other game with a save, by title. */
    val games: List<StatusRow>,
    /** By [StatusRow.key]. */
    val details: Map<String, GameDetails>,
    val onThor: Boolean,
    val lastCheckMs: Long?,
    val nowMs: Long,
    /** The game file being sent to RomM because it lacked the game, by name. */
    val uploadingGame: String? = null,
    /** Why watched emulators' last runs stopped, one "<emulator>: <reason>" line each. */
    val failures: List<String> = emptyList(),
    /** Android won't show SaveHalla's notifications, so what needs the player only shows here. */
    val notificationsOff: Boolean = false,
    /** SaveHalla has read RomM's games, so it knows which ones RomM lacks. */
    val rommRead: Boolean = true,
    /** Saves also come down from RomM by themselves. */
    val pulls: Boolean = false,
    /** Why the root helper didn't start, and what the player can do. */
    val helperProblem: LaunchResult? = null,
) {
    /** The game with [key], or the one the screen starts with. */
    fun focused(key: String?): StatusRow? = StatusList.focused(key, needs, games)
}

/** The game the Status screen has focused, with the screen's state, for the bottom screen. */
data class FocusUi(
    val row: StatusRow,
    val state: StatusUiState,
)

/** What the screen can ask for. The activity wires each to the view model or a destination. */
data class StatusActions(
    val onFocusGame: (StatusRow) -> Unit = {},
    val onOpen: (StatusRow) -> Unit = {},
    val onOlderSaves: (StatusRow) -> Unit = {},
    val onAnswerNext: () -> Unit = {},
    /** Asks which core plays a game whose save is only in RomM. */
    val onPickCore: (StatusRow) -> Unit = {},
    val onMoveSave: (StatusRow) -> Unit = {},
    val onForgetCore: (StatusRow) -> Unit = {},
    val onUploadNow: (StatusRow) -> Unit = {},
    val onStartHelper: () -> Unit = {},
    /** Starts the helper with the start file, after root didn't work. */
    val onStartFile: () -> Unit = {},
    val onAllowFiles: () -> Unit = {},
    val onAllowNotifications: () -> Unit = {},
    val onAddFolder: () -> Unit = {},
    /** What the chosen game's panel shows, on whichever screen it is. */
    val panel: PanelState = PanelState(),
)

/** Set on a game row that waits for the player's answer, which the row shows in amber. */
val NeedsAnswer = SemanticsPropertyKey<Boolean>("NeedsAnswer")
internal var SemanticsPropertyReceiver.needsAnswer by NeedsAnswer

const val SUMMARY_TAG = "summary"

/** The focused game's column, which moves to the bottom screen on a device that has one. */
const val FOCUS_COLUMN_TAG = "focus-column"
private const val WIDE_DP = 600

/** How much of a narrow screen the focused game may take from the list. */
private const val PANEL_SHARE = 0.45f

@Composable
fun StatusScreen(
    state: StatusUiState,
    actions: StatusActions,
    modifier: Modifier = Modifier,
    mode: SyncMode = SyncMode.BACKUP_ONLY,
    /** The second screen shows the chosen game and what the buttons do, so this screen drops both. */
    panelElsewhere: Boolean = false,
    /** Opens the changelog of a new version of SaveHalla. Null without one that waits for the player. */
    onUpdate: (() -> Unit)? = null,
) {
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.focused(selectedKey)
    val panel = actions.panel
    val select = { row: StatusRow ->
        selectedKey = row.key
        panel.chosen(row)
    }
    // A sync of it changes what RomM has.
    LaunchedEffect(selected?.key, selected?.atMs) { selected?.let(actions.onFocusGame) }
    val open = panel.pageOf(selected) != PanelPage.OVERVIEW
    BackHandler(open, panel::back)
    var filter by rememberSaveable { mutableStateOf(StatusFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val shown =
        remember(state.needs, state.games, filter, query) { StatusList.of(state.needs, state.games, filter, query) }
    val lines = rememberLines(state.failures, shown, filter, query)
    val line = lines.action
    SideEffect { panel.line = line }
    Column(modifier.fillMaxSize().gamepad(state, selected, actions).focusedWhile(open)) {
        StatusTitle(mode, FilterChoice(filter) { filter = it }, query, { query = it }, onUpdate)
        Headline(state, actions)
        val list = @Composable { listModifier: Modifier ->
            val empty = if (shown.isEmpty) emptyText(state, filter, query) else null
            GameList(state, shown, empty, lines, selected.takeIf { selectedKey != null }, select, actions, listModifier)
        }
        val beside = selected.takeUnless { panelElsewhere }
        ListAndPanel(open && !panelElsewhere, Modifier.weight(1f), list) { size, panelModifier ->
            beside?.let { FramedPanel(it, state, actions, size, panelModifier.testTag(FOCUS_COLUMN_TAG)) }
        }
        ButtonLegend(
            if (panelElsewhere) emptyList() else panelLegend(selected, panel, state.needs.isNotEmpty()),
            state.lastCheckMs?.let { stringResource(R.string.last_check, time(it, state.nowMs)) },
            Modifier.padding(top = 6.dp),
        )
    }
}

/** The panel beside the list, or under it on a narrow screen, where a page that is [open] covers the list. */
@Composable
private fun ListAndPanel(
    open: Boolean,
    modifier: Modifier,
    list: @Composable (Modifier) -> Unit,
    panel: @Composable (PanelSize, Modifier) -> Unit,
) = BoxWithConstraints(modifier.fillMaxWidth()) {
    if (maxWidth >= WIDE_DP.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            list(Modifier.weight(1f))
            panel(PanelSize.COLUMN, Modifier.width(290.dp).fillMaxHeight())
        }
    } else {
        // One height for all games, else a taller panel would cover the row that the player just went to.
        val share = maxHeight * PANEL_SHARE
        Column {
            // Under an open page the list keeps its place and the focus.
            list(Modifier.weight(1f).semantics { if (open) hideFromAccessibility() })
            if (!open) panel(PanelSize.STRIP, Modifier.fillMaxWidth().height(share))
        }
        if (open) panel(PanelSize.STRIP, Modifier.fillMaxSize())
    }
}

/** Why the list has nothing in it. */
@Composable
private fun emptyText(
    state: StatusUiState,
    filter: StatusFilter,
    query: String,
): String =
    when {
        query.isNotBlank() -> stringResource(R.string.games_empty_search, query.trim())
        filter == StatusFilter.NEEDS_ANSWER -> stringResource(R.string.games_empty_needs_answer)
        !state.rommRead -> stringResource(R.string.games_romm_not_read)
        filter == StatusFilter.RECENT -> stringResource(R.string.games_empty_recent)
        filter == StatusFilter.NOT_BACKED_UP -> stringResource(R.string.games_empty_not_backed_up)
        else -> stringResource(R.string.games_empty)
    }

internal fun canUpload(row: StatusRow) =
    !row.kind.asks &&
        !row.kind.notBackedUp &&
        row.kind != RowKind.UPLOADING &&
        row.kind != RowKind.ONLY_IN_ROMM

/** RomM or this device can have older saves of [row], as RomM has its game. */
internal fun hasOlderSaves(row: StatusRow) =
    row.kind == RowKind.CONFLICT || (!row.kind.asks && (row.matchedBy != null || row.atMs != null))

@Composable
private fun Headline(
    state: StatusUiState,
    actions: StatusActions,
) {
    val summary = state.summary
    val asks = summary is Summary.NeedsAnswer
    Column(Modifier.padding(top = 4.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            summaryText(summary, state.onThor),
            Modifier.testTag(SUMMARY_TAG),
            style = MaterialTheme.typography.displaySmall,
            color = if (asks) Tokens.NeedsAnswer else Tokens.Text,
            fontWeight = if (asks) FontWeight.Medium else FontWeight.Light,
        )
        state.uploadingGame?.let {
            Text(
                stringResource(R.string.upload_progress, it),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.TextSecondary,
            )
        }

        if (summary == Summary.HelperStopped) {
            state.helperProblem?.text()?.let {
                Text(
                    stringResource(it.id, it.detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Tokens.TextSecondary,
                )
            }
            Button(actions.onStartHelper) { Text(stringResource(R.string.action_start_helper)) }
            if (state.helperProblem?.offersStartFile() == true) {
                OutlinedButton(actions.onStartFile) { Text(stringResource(R.string.starter_script)) }
            }
        }
        if (summary == Summary.NoFilesAccess) {
            Button(actions.onAllowFiles) { Text(stringResource(R.string.action_allow_files)) }
        }
        if (state.notificationsOff) {
            Text(
                stringResource(R.string.status_notifications_off),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.NeedsAnswer,
            )
            Button(actions.onAllowNotifications) { Text(stringResource(R.string.action_allow_notifications)) }
        }
    }
}

/** What is going on now, or null when [summary] is about something else. */
@Composable
private fun busyText(summary: Summary): String? =
    when (summary) {
        is Summary.Uploading ->
            countedText(summary.games, R.string.status_uploading_one, R.plurals.status_uploading_many)
        is Summary.Checking ->
            countedText(summary.emulators, R.string.status_checking_one, R.plurals.status_checking_many)
        else -> null
    }

@Composable
private fun countedText(
    names: List<String>,
    @StringRes one: Int,
    @PluralsRes many: Int,
): String = names.singleOrNull()?.let { stringResource(one, it) } ?: pluralStringResource(many, names.size, names.size)

@Composable
private fun summaryText(
    summary: Summary,
    onThor: Boolean,
): String =
    when (summary) {
        Summary.AllInRomm ->
            stringResource(if (onThor) R.string.status_all_in_romm_thor else R.string.status_all_in_romm)
        is Summary.Uploading, is Summary.Checking -> busyText(summary).orEmpty()
        is Summary.NeedsAnswer -> pluralStringResource(R.plurals.status_needs_answer, summary.count, summary.count)
        is Summary.Scanning -> pluralStringResource(R.plurals.status_scanning, summary.games, summary.games)
        is Summary.Waiting -> pluralStringResource(R.plurals.status_waiting, summary.count, summary.count)
        is Summary.Failing -> pluralStringResource(R.plurals.status_failing, summary.count, summary.count)
        is Summary.Noted -> pluralStringResource(R.plurals.status_noted, summary.count, summary.count)
        is Summary.LeftOut -> pluralStringResource(R.plurals.status_left_out, summary.count, summary.count)
        Summary.HelperStopped -> stringResource(R.string.status_helper_stopped)
        Summary.NoFilesAccess -> stringResource(R.string.status_no_files_access)
        Summary.SignedOut -> stringResource(R.string.status_signed_out)
        Summary.Empty -> stringResource(R.string.status_empty)
    }
