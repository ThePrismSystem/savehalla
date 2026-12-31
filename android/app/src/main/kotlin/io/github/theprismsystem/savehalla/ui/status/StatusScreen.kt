package io.github.theprismsystem.savehalla.ui.status

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusFilter
import io.github.theprismsystem.savehalla.core.status.StatusList
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.onButtonPress
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** What the focus column shows for a game beyond its row. */
data class FocusDetails(
    val romId: Int?,
    /** The sigil layout of the saves its versions are counted from, where known. */
    val layout: String?,
    val deviceAtMs: Long?,
    val rommAtMs: Long?,
    val emulatorVersion: String?,
    val stateSlots: List<Int>,
    val versions: Int?,
)

data class StatusUiState(
    val summary: Summary,
    val needs: List<StatusRow>,
    /** Every other game with a save, by title. */
    val games: List<StatusRow>,
    /** By [StatusRow.key]. */
    val details: Map<String, FocusDetails>,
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
) {
    /** The game with [key], or the one the screen starts with. */
    fun focused(key: String?): StatusRow? =
        (needs + games).firstOrNull { it.key == key } ?: StatusList.firstChoice(needs, games)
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
    val onUploadNow: (StatusRow) -> Unit = {},
    val onStartHelper: () -> Unit = {},
    val onAllowFiles: () -> Unit = {},
    val onAllowNotifications: () -> Unit = {},
    val onAddFolder: () -> Unit = {},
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
    /** The bottom screen shows the focused game and the face-button legend, so this screen drops both. */
    panelElsewhere: Boolean = false,
) {
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.focused(selectedKey)
    val select = { row: StatusRow ->
        selectedKey = row.key
        actions.onFocusGame(row)
    }
    var filter by rememberSaveable { mutableStateOf(StatusFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val shown =
        remember(state.needs, state.games, filter, query) { StatusList.of(state.needs, state.games, filter, query) }
    val lines = rememberLines(state.failures, shown, filter, query)
    AnswerNextFromAnywhere(actions)
    Column(
        modifier.fillMaxSize().onButtonPress {
            when (it) {
                Key.ButtonX -> true.also { actions.onAnswerNext() }
                Key.ButtonY -> selected?.takeIf(::canUpload)?.let(actions.onUploadNow) != null
                else -> false
            }
        },
    ) {
        StatusTitle(mode, filter, { filter = it }, query, { query = it })
        Headline(state, actions)
        val list = @Composable { listModifier: Modifier ->
            val empty = if (shown.isEmpty) emptyText(state, filter, query) else null
            GameList(state, shown, empty, lines, selected.takeIf { selectedKey != null }, select, actions, listModifier)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val panel = @Composable { panelModifier: Modifier ->
                selected?.takeUnless { panelElsewhere }?.let {
                    FocusPanel(it, state, actions, panelModifier.testTag(FOCUS_COLUMN_TAG), scrolls = true)
                }
            }
            if (maxWidth >= WIDE_DP.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    list(Modifier.weight(1f))
                    panel(Modifier.width(286.dp))
                }
            } else {
                Column {
                    list(Modifier.weight(1f))
                    panel(Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight * PANEL_SHARE))
                }
            }
        }
        ButtonLegend(
            if (panelElsewhere) emptyList() else statusLegend(),
            state.lastCheckMs?.let { stringResource(R.string.last_check, time(it, state.nowMs)) },
            Modifier.padding(top = 6.dp),
        )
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

/** X opens the next question also while no row has the focus, as after a tap on the navigation rail. */
@Composable
private fun AnswerNextFromAnywhere(actions: StatusActions) {
    val view = LocalView.current
    val current by rememberUpdatedState(actions)
    DisposableEffect(view) {
        val listener =
            ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
                val pressed = event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BUTTON_X
                if (pressed && event.repeatCount == 0) current.onAnswerNext()
                pressed
            }
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
}

/** What the face buttons do on the Status screen. */
@Composable
internal fun statusLegend(): List<LegendItem> =
    listOf(
        LegendItem("A", stringResource(R.string.action_older_saves)),
        LegendItem("X", stringResource(R.string.legend_answer_next)),
        LegendItem("Y", stringResource(R.string.action_upload_now)),
        LegendItem("L1 R1", stringResource(R.string.legend_consoles)),
    )

internal fun canUpload(row: StatusRow) = !row.kind.asks && !row.kind.notBackedUp && row.kind != RowKind.UPLOADING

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
            summaryText(summary),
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
            Button(actions.onStartHelper) { Text(stringResource(R.string.action_start_helper)) }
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

@Composable
private fun uploadingText(games: List<String>): String =
    games.singleOrNull()?.let { stringResource(R.string.status_uploading_one, it) }
        ?: pluralStringResource(R.plurals.status_uploading_many, games.size, games.size)

@Composable
private fun summaryText(summary: Summary): String =
    when (summary) {
        Summary.AllInRomm -> stringResource(R.string.status_all_in_romm)
        is Summary.Uploading -> uploadingText(summary.games)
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
