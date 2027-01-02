package io.github.theprismsystem.savehalla.ui.conflict

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.FocusedAnswer
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.SecondaryButton
import io.github.theprismsystem.savehalla.ui.shell.Small
import io.github.theprismsystem.savehalla.ui.shell.answer
import io.github.theprismsystem.savehalla.ui.shell.onButtonPress
import io.github.theprismsystem.savehalla.ui.status.SlotCard
import io.github.theprismsystem.savehalla.ui.theme.Tokens

const val CONFLICT_TAG = "conflict"

/**
 * Asks which of two changed saves to keep. A gives the answer that has the focus, which is RomM's until the player
 * goes to another one. B keeps this device's and X decides later.
 */
@Composable
fun ConflictScreen(
    state: ConflictUiState,
    now: Long,
    onAnswer: (Choice) -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onLater)
    val focus = remember { FocusRequester() }
    val keepRomm = stringResource(R.string.conflict_keep_romm)
    val keepDevice = stringResource(R.string.conflict_keep_device)
    val later = stringResource(R.string.conflict_later)
    val labels = listOf(keepRomm, keepDevice, later)
    val first = remember { FocusRequester() }
    val focused = remember { FocusedAnswer() }
    var onScreen by remember { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(start = 40.dp, end = 40.dp, top = 22.dp)
            .testTag(CONFLICT_TAG)
            .onButtonPress { key ->
                // The screen itself has the focus first, and a direction would not go to what is in it.
                val enters = onScreen && key in DIRECTIONS
                if (enters) first.requestFocus()
                enters || faceButton(key, focused, onAnswer, onLater)
            }.focusRequester(focus)
            .onFocusChanged { onScreen = it.isFocused }
            .focusable(),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Question(state)
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SlotCard(
                    stringResource(R.string.this_device),
                    state.hereMs,
                    stringResource(R.string.save_played_in, state.emulator),
                    now,
                    Modifier.weight(1f),
                    noDate = if (state.conflict.local.isEmpty()) R.string.slot_empty else R.string.slot_shared_card,
                )
                SlotCard(
                    stringResource(R.string.romm),
                    state.rommMs,
                    rommFooter(state.rommEmulator, state.rommDevice),
                    now,
                    Modifier.weight(1f),
                )
            }
            if (state.rommEmulator == null) UploadDateNote()
            Choices(labels, focused, first, onAnswer, onLater)
            Small(noteText(state), modifier = Modifier.padding(top = 16.dp, bottom = 12.dp))
        }
        ButtonLegend(
            listOf(LegendItem("A", labels[focused.index]), LegendItem("B", keepDevice), LegendItem("X", later)),
            null,
        )
        Spacer(Modifier.padding(bottom = 4.dp))
    }
    LaunchedEffect(state.key) { focus.requestFocus() }
}

/** What becomes of the save or state that isn't kept. */
@Composable
private fun noteText(state: ConflictUiState): String =
    stringResource(
        when {
            state.slot == null && state.keepsBackups -> R.string.conflict_note_forever
            state.slot == null -> R.string.conflict_note
            state.keepsBackups -> R.string.conflict_state_note_forever
            else -> R.string.conflict_state_note
        },
    )

/** Where RomM's save is from: the emulator and the device it was played in, else the device it came from. */
@Composable
internal fun rommFooter(
    emulator: String?,
    device: String?,
): String =
    when {
        emulator != null && device != null -> stringResource(R.string.save_played_on, emulator, device)
        emulator != null -> stringResource(R.string.save_played_in, emulator)
        device != null -> stringResource(R.string.save_uploaded_from, device)
        else -> stringResource(R.string.save_uploaded)
    }

/** That RomM's date can be later than when the save was played. */
@Composable
internal fun UploadDateNote() {
    Small(
        stringResource(R.string.save_upload_date_note),
        color = Tokens.NeedsAnswer,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** The three answers, [labels] in the order keep RomM's, keep this device's, decide later. */
@Composable
private fun Choices(
    labels: List<String>,
    focused: FocusedAnswer,
    first: FocusRequester,
    onAnswer: (Choice) -> Unit,
    onLater: () -> Unit,
) {
    // Wraps on a phone held upright, where the three don't fit on one line.
    FlowRow(
        Modifier.padding(top = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button({ onAnswer(Choice.KEEP_ROMM) }, Modifier.focusRequester(first).answer(focused, 0)) { Text(labels[0]) }
        SecondaryButton(labels[1], { onAnswer(Choice.KEEP_DEVICE) }, Modifier.answer(focused, 1))
        TextButton(onLater, Modifier.answer(focused, 2)) { Text(labels[2], color = Tokens.TextSecondary) }
    }
}

private val DIRECTIONS = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

private fun faceButton(
    key: Key,
    focused: FocusedAnswer,
    onAnswer: (Choice) -> Unit,
    onLater: () -> Unit,
): Boolean =
    when (key) {
        Key.ButtonA ->
            true.also {
                when (focused.index) {
                    0 -> onAnswer(Choice.KEEP_ROMM)
                    1 -> onAnswer(Choice.KEEP_DEVICE)
                    else -> onLater()
                }
            }
        Key.ButtonB -> true.also { onAnswer(Choice.KEEP_DEVICE) }
        Key.ButtonX -> true.also { onLater() }
        else -> false
    }

/** What changed, and why the last answer didn't go through if it didn't. */
@Composable
private fun Question(state: ConflictUiState) {
    Text(
        stringResource(R.string.conflict_title),
        style = MaterialTheme.typography.displaySmall,
        color = Tokens.Text,
    )
    Text(
        state.slot?.let { stringResource(R.string.conflict_state_body, state.title, it) }
            ?: stringResource(R.string.conflict_body, state.title),
        Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = Tokens.TextSecondary,
    )
}
