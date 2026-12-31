package io.github.theprismsystem.savehalla.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.CardSave
import io.github.theprismsystem.savehalla.core.backup.shownName
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** A game a save can be from, by its [path]. */
data class SaveOwner(
    val path: String,
    val title: String,
    /** It has the save now, so the player is changing their answer. */
    val current: Boolean = false,
)

data class WhichSaveUiState(
    val save: CardSave,
    /** The system whose games share the card. */
    val console: String,
    val owners: List<SaveOwner>,
)

/** Asks which game a save on a shared card is from. [onAnswer] gets the game's path, or null for none of these. */
@Composable
fun WhichSaveScreen(
    state: WhichSaveUiState,
    onAnswer: (String?) -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) = QuestionScreen(
    stringResource(R.string.save_title),
    stringResource(R.string.save_body, state.save.shownName, state.console),
    state.owners.map { owner ->
        val lines =
            listOfNotNull(
                owner.path.substringAfterLast('/'),
                stringResource(R.string.save_current).takeIf { owner.current },
            )
        Option(owner.title, lines) { onAnswer(owner.path) }
    },
    onLater,
    modifier,
) {
    if (state.owners.none { it.current }) {
        OutlinedButton({ onAnswer(null) }, border = BorderStroke(1.dp, Tokens.Primary)) {
            Text(stringResource(R.string.save_none), color = Tokens.LinkPressed)
        }
    }
}
