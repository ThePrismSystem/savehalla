package io.github.theprismsystem.savehalla.ui.launch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.status.SlotCard
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** A game RomM has a newer save for: when each side's save changed, and whether this device's did too. */
data class LaunchGameUi(
    val title: String,
    val hereMs: Long?,
    val rommMs: Long?,
    val conflict: Boolean,
)

data class LaunchUi(
    val games: List<LaunchGameUi>,
)

/** Offers RomM's newer saves over the starting emulator: A takes them, B keeps this device's. */
@Composable
fun LaunchPopupContent(
    ui: LaunchUi,
    now: Long,
    onAnswer: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val useRomm = stringResource(R.string.launch_use_romm)
    val keepHere = stringResource(R.string.launch_keep_here)
    Box(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                event.type == KeyEventType.KeyDown && answer(event.key, onAnswer)
            }.focusRequester(focus)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            Modifier.widthIn(max = 640.dp).padding(24.dp),
            shape = RoundedCornerShape(16.dp),
            color = Tokens.Ground,
            border = BorderStroke(1.dp, Tokens.Outline),
        ) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                Text(
                    pluralStringResource(R.plurals.launch_title, ui.games.size, ui.games.size),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Tokens.Text,
                )
                ui.games.forEach { Game(it, now) }
                Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ onAnswer(true) }) { Text(useRomm) }
                    OutlinedButton({ onAnswer(false) }, border = BorderStroke(1.dp, Tokens.Primary)) {
                        Text(keepHere, color = Tokens.LinkPressed)
                    }
                }
                ButtonLegend(
                    listOf(LegendItem("A", useRomm), LegendItem("B", keepHere)),
                    null,
                    Modifier.padding(top = 12.dp),
                )
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun Game(
    game: LaunchGameUi,
    now: Long,
) {
    Text(game.title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = Tokens.Text)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SlotCard(stringResource(R.string.this_device), game.hereMs, null, now, Modifier.weight(1f))
        SlotCard(stringResource(R.string.romm), game.rommMs, null, now, Modifier.weight(1f))
    }
    if (game.conflict) {
        Text(
            stringResource(R.string.launch_conflict_note),
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Tokens.NeedsAnswer,
        )
    }
}

private fun answer(
    key: Key,
    onAnswer: (Boolean) -> Unit,
): Boolean =
    when (key) {
        Key.ButtonA -> true.also { onAnswer(true) }
        Key.ButtonB -> true.also { onAnswer(false) }
        else -> false
    }
