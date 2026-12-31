package io.github.theprismsystem.savehalla.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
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
) = QuestionScreen(
    stringResource(R.string.which_title),
    stringResource(if (state.sharesGame) R.string.which_body_shared else R.string.which_body, state.fileName),
    state.candidates.map {
        Option(
            it.name,
            listOf(
                it.detail?.let { detail -> stringResource(R.string.which_candidate_detail, it.platform, detail) }
                    ?: it.platform,
                it.fileName,
            ),
        ) { onAnswer(it.romId) }
    },
    onLater,
    modifier,
) {
    OutlinedButton({ onAnswer(null) }, border = BorderStroke(1.dp, Tokens.Primary)) {
        Text(stringResource(R.string.which_not_in_romm), color = Tokens.LinkPressed)
    }
}
