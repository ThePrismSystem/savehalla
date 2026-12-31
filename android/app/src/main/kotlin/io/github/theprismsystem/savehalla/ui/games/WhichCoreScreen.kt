package io.github.theprismsystem.savehalla.ui.games

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.theme.Tokens

/** Asks which core the player uses for a game. [onAnswer] also gets whether that goes for all games of the system. */
@Composable
fun WhichCoreScreen(
    state: WhichCoreUiState,
    onAnswer: (core: String, forSystem: Boolean) -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var all by rememberSaveable(state.key.toString()) { mutableStateOf(false) }
    QuestionScreen(
        stringResource(R.string.core_title),
        stringResource(R.string.core_body, state.title),
        state.choices.map { Option(it.label, listOf(it.name)) { onAnswer(it.name, all) } },
        onLater,
        modifier,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).toggleable(all, role = Role.Checkbox) { all = it },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(all, onCheckedChange = null)
            Text(
                stringResource(R.string.core_for_all, state.console),
                style = MaterialTheme.typography.bodyMedium,
                color = Tokens.Text,
            )
        }
    }
}
