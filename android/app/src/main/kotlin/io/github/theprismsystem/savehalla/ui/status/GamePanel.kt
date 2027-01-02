package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.GameDetails
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.share.UsePage
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Lines up the arrow with the text under it, as its button is larger. */
private val BACK_INSET = 12.dp

/** The panel beside or under the list, in a frame. */
@Composable
internal fun FramedPanel(
    row: StatusRow,
    state: StatusUiState,
    actions: StatusActions,
    size: PanelSize,
    modifier: Modifier,
) = Surface(
    modifier,
    shape = RoundedCornerShape(12.dp),
    color = Tokens.Surface,
    border = BorderStroke(1.dp, Tokens.OutlineVariant),
) {
    GamePanel(row, state, actions, size, Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
}

/** Everything known of one game's saves, or the page the player opened about it. */
@Composable
internal fun GamePanel(
    row: StatusRow,
    state: StatusUiState,
    actions: StatusActions,
    size: PanelSize,
    modifier: Modifier = Modifier,
) {
    val panel = actions.panel
    val details = state.details[row.key] ?: GameDetails()
    when (panel.pageOf(row)) {
        PanelPage.OVERVIEW -> Overview(row, state, details, actions, size, modifier)
        PanelPage.DETAILS -> DetailsPage(row, state, details, panel, size, modifier)
        PanelPage.OLDER -> OlderPage(row, state, panel, modifier)
        PanelPage.CONFIRM -> ConfirmPage(row, state, panel, modifier)
        PanelPage.USE -> UsePage(row, state.nowMs, panel, modifier)
    }
}

@Composable
private fun Overview(
    row: StatusRow,
    state: StatusUiState,
    details: GameDetails,
    actions: StatusActions,
    size: PanelSize,
    modifier: Modifier,
) {
    val pinned = size != PanelSize.STRIP
    val all = if (pinned) Modifier else Modifier.verticalScroll(rememberScrollState())
    val top = if (pinned) Modifier.verticalScroll(rememberScrollState()) else Modifier
    Column(modifier.then(all), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            top.then(if (pinned) Modifier.weight(1f) else Modifier),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(row.title, style = MaterialTheme.typography.titleMedium, color = Tokens.Text)
                Small(listOf(row.emulator, row.console).filter { it.isNotEmpty() }.joinToString(" · "))
            }
            if (!row.kind.asks && !row.kind.notBackedUp) Sides(row, state, details, size)
            State(row, state, details, actions.panel)
            uploadText(row)?.let { Small(it) }
        }
        Buttons(row, actions)
    }
}

@Composable
internal fun Small(
    text: String,
    color: Color = Tokens.TextSecondary,
) = Text(text, style = MaterialTheme.typography.bodySmall, color = color)

/** What the save's state means, or what became of the restore the player asked for. */
@Composable
private fun State(
    row: StatusRow,
    state: StatusUiState,
    details: GameDetails,
    panel: PanelState,
) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    panel.messageFor(row)?.let {
        Message(it)
        return@Column
    }
    if (row.kind.notBackedUp) {
        Text(
            stringResource(R.string.filter_not_backed_up),
            style = MaterialTheme.typography.labelLarge,
            color = Tokens.Text,
        )
    }
    val color =
        when {
            row.kind.asks || row.kind == RowKind.FAILED -> colorOf(row.kind)
            row.kind.notBackedUp -> Tokens.TextSecondary
            else -> Tokens.Text
        }
    Text(fullState(row, state, details), style = MaterialTheme.typography.bodyMedium, color = color)
    row.problem?.let { Small(it) }
    if (row.parted.isNotEmpty()) Small(stringResource(R.string.detail_parted, row.parted.joinToString(", ")))
    row.notCopied.forEach { (name, why) -> Small(stringResource(R.string.detail_not_copied, name, why), Tokens.Error) }
}

@Composable
private fun Buttons(
    row: StatusRow,
    actions: StatusActions,
) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (row.kind.asks) Button({ actions.onOpen(row) }) { Text(stringResource(R.string.action_answer)) }
    if (canUpload(row)) Button({ actions.onUploadNow(row) }) { Text(stringResource(R.string.action_upload_now)) }
    if (!row.kind.asks) {
        Quiet(stringResource(R.string.action_details)) { actions.panel.show(row, PanelPage.DETAILS) }
    }
    if (row.kind == RowKind.ONLY_IN_ROMM && row.candidates > 0) {
        Button({ actions.onPickCore(row) }) { Text(stringResource(R.string.action_choose_core)) }
    }
    if (!row.kind.asks && row.cardSaves.isNotEmpty()) {
        Quiet(stringResource(R.string.action_move_save)) { actions.onMoveSave(row) }
    }
    if (!row.kind.asks && row.coreAnswered) {
        Quiet(stringResource(R.string.action_forget_core)) { actions.onForgetCore(row) }
    }
    if (hasOlderSaves(row)) Quiet(stringResource(R.string.action_older_saves)) { actions.onOlderSaves(row) }
    if (row.usable) Quiet(stringResource(R.string.action_use)) { actions.panel.openUse(row) }
}

@Composable
internal fun Quiet(
    text: String,
    onClick: () -> Unit,
) = OutlinedButton(onClick, border = BorderStroke(1.dp, Tokens.Outline)) { Text(text, color = Tokens.Link) }

/** A page over the overview, with its [title] and the game's, and a way back. */
@Composable
internal fun Page(
    title: String,
    row: StatusRow,
    panel: PanelState,
    modifier: Modifier,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier.onFocusChanged { panel.buttonFocused = it.hasFocus },
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp - BACK_INSET),
    ) {
        IconButton(panel::back, Modifier.offset(x = -BACK_INSET)) {
            Icon(
                painterResource(R.drawable.ic_back),
                stringResource(R.string.action_back),
                Modifier.size(24.dp),
                tint = Tokens.Link,
            )
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Tokens.Text)
            Text(
                row.title,
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(panel.scroll), content = content)
    footer?.invoke()
}

/** What the buttons of a gamepad do for [row] now. [asks] says whether a question waits. */
@Composable
internal fun panelLegend(
    row: StatusRow?,
    panel: PanelState,
    asks: Boolean,
): List<LegendItem> {
    val back = LegendItem("B", stringResource(R.string.action_back))
    val restore = LegendItem("A", stringResource(R.string.versions_restore))
    return when (panel.pageOf(row)) {
        PanelPage.OVERVIEW -> overviewLegend(row, panel.line, asks)
        PanelPage.DETAILS -> listOf(back)
        PanelPage.OLDER -> if (panel.saves.isEmpty()) listOf(back) else listOf(restore, back)
        PanelPage.CONFIRM -> listOf(restore, LegendItem("B", stringResource(R.string.action_cancel)))
        PanelPage.USE ->
            listOfNotNull(
                LegendItem("A", stringResource(R.string.legend_select)),
                LegendItem("X", stringResource(R.string.use_copy)).takeIf { panel.use.chosen.isNotEmpty() },
                back,
            )
    }
}

@Composable
private fun overviewLegend(
    row: StatusRow?,
    line: LineAction?,
    asks: Boolean,
): List<LegendItem> =
    listOfNotNull(
        when {
            line == LineAction.OPEN -> R.string.legend_open
            line == LineAction.CLOSE -> R.string.legend_close
            line == LineAction.NOTHING || row == null -> null
            row.kind.asks -> R.string.action_answer
            hasOlderSaves(row) -> R.string.action_older_saves
            else -> null
        }?.let { LegendItem("A", stringResource(it)) },
        LegendItem("\u2630", stringResource(R.string.action_details)).takeIf { row != null && !row.kind.asks },
        LegendItem("X", stringResource(R.string.legend_answer_next)).takeIf { asks },
        LegendItem("Y", stringResource(R.string.action_upload_now)).takeIf { row != null && canUpload(row) },
        LegendItem("R1", stringResource(R.string.action_use)).takeIf { row?.usable == true },
    )
