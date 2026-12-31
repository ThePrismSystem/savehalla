package io.github.theprismsystem.savehalla.ui.conflict

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.onButtonPress
import io.github.theprismsystem.savehalla.ui.status.SlotCard
import io.github.theprismsystem.savehalla.ui.theme.Tokens

const val CONFLICT_TAG = "conflict"

/** Asks which of two changed saves to keep: A keeps RomM's, B this device's, X decides later. */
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
    Column(
        modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(start = 40.dp, end = 40.dp, top = 22.dp)
            .testTag(CONFLICT_TAG)
            .onButtonPress { faceButton(it, onAnswer, onLater) }
            .focusRequester(focus)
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
            Choices(listOf(keepRomm, keepDevice, later), onAnswer, onLater)
            Text(
                noteText(state),
                Modifier.padding(top = 16.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
            )
        }
        ButtonLegend(listOf(LegendItem("A", keepRomm), LegendItem("B", keepDevice), LegendItem("X", later)), null)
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
    Text(
        stringResource(R.string.save_upload_date_note),
        Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = Tokens.NeedsAnswer,
    )
}

/** The three answers, [labels] in the order keep RomM's, keep this device's, decide later. */
@Composable
private fun Choices(
    labels: List<String>,
    onAnswer: (Choice) -> Unit,
    onLater: () -> Unit,
) {
    // Wraps on a phone held upright, where the three don't fit on one line.
    FlowRow(
        Modifier.padding(top = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button({ onAnswer(Choice.KEEP_ROMM) }) { Text(labels[0]) }
        OutlinedButton({ onAnswer(Choice.KEEP_DEVICE) }, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(labels[1], color = Tokens.LinkPressed)
        }
        TextButton(onLater) { Text(labels[2], color = Tokens.TextSecondary) }
    }
}

private fun faceButton(
    key: Key,
    onAnswer: (Choice) -> Unit,
    onLater: () -> Unit,
): Boolean =
    when (key) {
        Key.ButtonA -> true.also { onAnswer(Choice.KEEP_ROMM) }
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
