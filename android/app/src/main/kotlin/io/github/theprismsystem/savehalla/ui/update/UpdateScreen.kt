package io.github.theprismsystem.savehalla.ui.update

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.update.AutoBlock
import io.github.theprismsystem.savehalla.core.update.NoteLine
import io.github.theprismsystem.savehalla.core.update.Release
import io.github.theprismsystem.savehalla.core.update.notesOf
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.theme.Tokens
import kotlinx.coroutines.launch

const val UPDATE_TAG = "update"
const val NOTES_TAG = "update-notes"
private const val WIDE_DP = 700
private const val SCROLL_DP = 120

/** The changelog of the new version, and whether to install it now: A updates, B leaves it for later. */
@Composable
fun UpdateScreen(
    state: UpdateUi,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
) {
    val newest = state.newest ?: return
    val update = stringResource(R.string.action_update)
    val later = stringResource(R.string.action_later)
    val busy = state.step != null
    val go = { if (!busy) onUpdate() }
    val legend = listOfNotNull(LegendItem("A", update).takeUnless { busy }, LegendItem("B", later))
    ChangelogPage(state.state.newer, legend, onConfirm = go, onBack = onLater, side = {
        Title(stringResource(R.string.update_title, newest.version), stringResource(R.string.update_body))
        Fact(stringResource(R.string.update_have), state.version)
        releaseDate(newest)?.let { Fact(stringResource(R.string.update_released), it) }
        Fact(
            stringResource(R.string.update_download),
            stringResource(R.string.update_megabytes, megabytes(newest.size)),
        )
        Note(stringResource(if (state.asks) R.string.update_checked_asks else R.string.update_checked))
        if (state.block == AutoBlock.RUN_SCRIPT) Note(stringResource(R.string.update_start_helper))
    }) {
        val step = state.step
        if (step == null) {
            state.state.problem?.let { Note(stringResource(problemText(it)), error = true) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(go) { Text(update) }
                TextButton(onLater) { Text(later, color = Tokens.TextSecondary) }
            }
        } else {
            StepProgress(step, newest.version)
        }
    }
}

/** What an automatic update changed, shown once. */
@Composable
fun WhatsNewScreen(
    state: UpdateUi,
    onContinue: () -> Unit,
) {
    val news = state.whatsNew ?: return
    val proceed = stringResource(R.string.action_continue)
    ChangelogPage(news.releases, listOf(LegendItem("A", proceed)), onConfirm = onContinue, onBack = onContinue, side = {
        Title(
            stringResource(R.string.whats_new_title, news.releases.firstOrNull()?.version ?: state.version),
            stringResource(R.string.whats_new_body, dateAndTime(news.atMs, state.nowMs)),
        )
        Fact(stringResource(R.string.whats_new_before), news.from)
        state.helperRunning?.let {
            val running = if (it) R.string.whats_new_helper_running else R.string.whats_new_helper_stopped
            Fact(stringResource(R.string.whats_new_helper), stringResource(running))
        }
        Note(stringResource(R.string.whats_new_note))
    }) { Button(onContinue) { Text(proceed) } }
}

/** The [releases]' notes beside what the page is about, or under it on a narrow screen. The [buttons] stay in sight. */
@Composable
private fun ChangelogPage(
    releases: List<Release>,
    legend: List<LegendItem>,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    side: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
) {
    BackHandler(onBack = onBack)
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .testTag(UPDATE_TAG)
            .pageKeys(scroll, onConfirm, onBack)
            .focusRequester(focus)
            .focusable(),
    ) {
        val wide = maxWidth >= WIDE_DP.dp
        val edge = if (wide) 40.dp else 20.dp
        Column(Modifier.padding(start = edge, end = edge, top = 22.dp, bottom = 4.dp)) {
            if (wide) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    Column(
                        Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        side()
                        buttons()
                    }
                    Notes(releases, Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll))
                }
            } else {
                Column(
                    Modifier.weight(1f).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    side()
                    Notes(releases, Modifier.padding(top = 12.dp))
                }
                Column(
                    Modifier.padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { buttons() }
            }
            ButtonLegend(legend + LegendItem("D-pad", stringResource(R.string.legend_scroll)), null)
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A confirms and B goes back, wherever the focus is. Up and down on the D-pad or the left stick scroll. */
@Composable
private fun Modifier.pageKeys(
    scroll: ScrollState,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { SCROLL_DP.dp.toPx() }
    val steps = mapOf(Key.DirectionUp to -step, Key.DirectionDown to step)
    return onPreviewKeyEvent { event ->
        val down = event.type == KeyEventType.KeyDown
        // Held down, A would confirm again and again.
        val pressed = down && event.nativeKeyEvent.repeatCount == 0
        when (event.key) {
            Key.ButtonA -> true.also { if (pressed) onConfirm() }
            Key.ButtonB -> true.also { if (pressed) onBack() }
            in steps -> true.also { if (down) scope.launch { scroll.scrollBy(steps.getValue(event.key)) } }
            else -> false
        }
    }
}

@Composable
private fun Notes(
    releases: List<Release>,
    modifier: Modifier,
) = Column(modifier.testTag(NOTES_TAG), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    releases.forEach { release ->
        // One version's name is in the title already.
        if (releases.size > 1) {
            Text(
                release.version,
                Modifier.padding(top = 6.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = Tokens.Text,
            )
        }
        val lines = remember(release.notes) { notesOf(release.notes) }
        if (lines.isEmpty()) Note(stringResource(R.string.update_no_notes))
        lines.forEach { line -> Line(line) }
    }
}

@Composable
private fun Line(line: NoteLine) =
    when (line) {
        is NoteLine.Heading ->
            Text(
                line.text,
                Modifier.padding(top = 8.dp).semantics { heading() },
                style = MaterialTheme.typography.labelLarge,
                color = Tokens.Link,
            )
        is NoteLine.Item ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("\u2022", style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)
                Text(line.text, style = MaterialTheme.typography.bodyMedium, color = Tokens.Text)
            }
        is NoteLine.Paragraph -> Text(line.text, style = MaterialTheme.typography.bodyMedium, color = Tokens.Text)
    }

@Composable
private fun Title(
    title: String,
    body: String,
) {
    Text(
        title,
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.displaySmall,
        color = Tokens.Text,
    )
    Text(body, style = MaterialTheme.typography.bodyMedium, color = Tokens.TextSecondary)
}

@Composable
private fun Fact(
    name: String,
    value: String,
) = Row(
    Modifier
        .fillMaxWidth()
        .heightIn(min = 32.dp)
        .bottomDivider()
        .semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Tokens.TextSecondary)
    Text(value, style = MaterialTheme.typography.bodySmall, color = Tokens.Text)
}

@Composable
private fun Note(
    text: String,
    error: Boolean = false,
) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = if (error) Tokens.Error else Tokens.TextSecondary,
)
