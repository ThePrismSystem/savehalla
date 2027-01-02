package io.github.theprismsystem.savehalla.ui.launch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.ui.conflict.UploadDateNote
import io.github.theprismsystem.savehalla.ui.conflict.rommFooter
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.FocusedAnswer
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.SecondaryButton
import io.github.theprismsystem.savehalla.ui.shell.Small
import io.github.theprismsystem.savehalla.ui.shell.answer
import io.github.theprismsystem.savehalla.ui.status.SlotCard
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/**
 * A game RomM has another save for: when each side's save changed, and whether this device's did too. As in
 * the conflict question, [rommMs] is an upload's time unless it's known when that save was played in
 * [rommEmulator].
 */
data class LaunchGameUi(
    val title: String,
    val hereMs: Long?,
    val rommMs: Long?,
    val conflict: Boolean,
    val rommEmulator: String? = null,
    val rommDevice: String? = null,
    /** The save here is on a card with other games' saves, so [hereMs] isn't known. */
    val isOnSharedCard: Boolean = false,
)

data class LaunchUi(
    val games: List<LaunchGameUi>,
    /** The copy of a replaced save stays for good, not for 30 days. */
    val keepsBackups: Boolean = false,
)

/** The answers of the popup, in the order of their buttons. */
internal val LAUNCH_ANSWERS = listOf(Choice.KEEP_ROMM, Choice.KEEP_DEVICE)

/**
 * Offers RomM's newer saves over the starting emulator. The popup's window takes A, which gives the [focused]
 * answer, and B.
 */
@Composable
fun LaunchPopupContent(
    ui: LaunchUi,
    now: Long,
    onAnswer: (Choice) -> Unit,
    modifier: Modifier = Modifier,
    focused: FocusedAnswer = remember { FocusedAnswer() },
) {
    val useRomm = stringResource(R.string.launch_use_romm)
    // Without a change here there's no save to keep over RomM's: B only skips it for now.
    val keeps = ui.games.any { it.conflict }
    val keepHere = stringResource(if (keeps) R.string.launch_keep_here else R.string.launch_not_now)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Surface(
            Modifier.widthIn(max = 640.dp).padding(24.dp),
            shape = RoundedCornerShape(16.dp),
            color = Tokens.Ground,
            border = BorderStroke(1.dp, Tokens.Outline),
        ) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState())) {
                Text(
                    pluralStringResource(
                        if (keeps) R.plurals.launch_title_differs else R.plurals.launch_title,
                        ui.games.size,
                        ui.games.size,
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Tokens.Text,
                )
                ui.games.forEach { Game(it, now, ui.keepsBackups) }
                FlowRow(
                    Modifier.padding(top = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button({ onAnswer(Choice.KEEP_ROMM) }, Modifier.answer(focused, 0)) { Text(useRomm) }
                    SecondaryButton(keepHere, { onAnswer(Choice.KEEP_DEVICE) }, Modifier.answer(focused, 1))
                }
                ButtonLegend(
                    listOf(LegendItem("A", listOf(useRomm, keepHere)[focused.index]), LegendItem("B", keepHere)),
                    null,
                    Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun Game(
    game: LaunchGameUi,
    now: Long,
    keepsBackups: Boolean,
) {
    Text(game.title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = Tokens.Text)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SlotCard(
            stringResource(R.string.this_device),
            game.hereMs,
            null,
            now,
            Modifier.weight(1f),
            noDate = if (game.isOnSharedCard) R.string.slot_shared_card else R.string.slot_empty,
        )
        SlotCard(
            stringResource(R.string.romm),
            game.rommMs,
            rommFooter(game.rommEmulator, game.rommDevice),
            now,
            Modifier.weight(1f),
        )
    }
    if (game.conflict && game.rommEmulator == null) UploadDateNote()
    if (game.conflict) {
        Small(
            stringResource(if (keepsBackups) R.string.launch_conflict_note_forever else R.string.launch_conflict_note),
            color = Tokens.NeedsAnswer,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
