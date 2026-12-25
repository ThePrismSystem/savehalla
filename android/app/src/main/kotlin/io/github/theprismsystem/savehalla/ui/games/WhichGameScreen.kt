package io.github.theprismsystem.savehalla.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.onButtonPress
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** A RomM game the file could be. [detail] is its regions and revision, when RomM has them. */
data class Candidate(
    val romId: Int,
    val name: String,
    val platform: String,
    val detail: String?,
    val fileName: String,
)

data class WhichGameUiState(
    val path: String,
    val fileName: String,
    val candidates: List<Candidate>,
) {
    /** The file matches one RomM game, and another file with saves of its own matches it too. */
    val sharesGame: Boolean get() = candidates.size == 1
}

/** Asks which RomM game a file is. [onAnswer] gets a RomM game ID, or null for "It's not in RomM". */
@Composable
fun WhichGameScreen(
    state: WhichGameUiState,
    onAnswer: (Int?) -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onLater)
    val first = remember { FocusRequester() }
    Column(
        modifier
            .fillMaxSize()
            // A opened this from the Status screen, and may still be held.
            .onButtonPress { false }
            .safeDrawingPadding()
            .padding(start = 40.dp, end = 40.dp, top = 22.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.which_title),
                style = MaterialTheme.typography.displaySmall,
                color = Tokens.Text,
            )
            Text(
                if (state.sharesGame) {
                    stringResource(R.string.which_body_shared, state.fileName)
                } else {
                    stringResource(R.string.which_body, state.fileName)
                },
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.TextSecondary,
            )
            FlowRow(
                Modifier.padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                maxItemsInEachRow = CARDS_PER_ROW,
            ) {
                state.candidates.forEachIndexed { index, candidate ->
                    CandidateCard(
                        candidate,
                        if (index ==
                            0
                        ) {
                            first
                        } else {
                            null
                        },
                        Modifier.weight(1f),
                    ) { onAnswer(candidate.romId) }
                }
            }
            Row(Modifier.padding(top = 18.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ onAnswer(null) }, border = BorderStroke(1.dp, Tokens.Primary)) {
                    Text(stringResource(R.string.which_not_in_romm), color = Tokens.LinkPressed)
                }
                TextButton(onLater) { Text(stringResource(R.string.which_later), color = Tokens.TextSecondary) }
            }
        }
        ButtonLegend(listOf(LegendItem("A", stringResource(R.string.which_pick))), null)
        Spacer(Modifier.padding(bottom = 4.dp))
    }
    LaunchedEffect(state.path) { first.requestFocus() }
}

private const val CARDS_PER_ROW = 3

@Composable
private fun CandidateCard(
    candidate: Candidate,
    requester: FocusRequester?,
    modifier: Modifier,
    onPick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ring = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    Surface(
        onClick = onPick,
        modifier = requester?.let { modifier.focusRequester(it) } ?: modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (ring) Tokens.SurfaceHigh else Tokens.Surface,
        border = if (ring) BorderStroke(2.dp, Tokens.Primary) else BorderStroke(1.dp, Tokens.Outline),
        interactionSource = interaction,
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(candidate.name, style = MaterialTheme.typography.titleLarge, color = Tokens.Text)
            Text(
                candidate.detail?.let { stringResource(R.string.which_candidate_detail, candidate.platform, it) }
                    ?: candidate.platform,
                style = MaterialTheme.typography.bodySmall,
                color = Tokens.TextSecondary,
            )
            Text(candidate.fileName, style = MaterialTheme.typography.bodySmall, color = Tokens.TextSecondary)
        }
    }
}
