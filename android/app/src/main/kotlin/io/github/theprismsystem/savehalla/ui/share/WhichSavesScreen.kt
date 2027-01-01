package io.github.theprismsystem.savehalla.ui.share

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.ui.shell.ButtonLegend
import io.github.theprismsystem.savehalla.ui.shell.LegendItem
import io.github.theprismsystem.savehalla.ui.shell.bottomDivider
import io.github.theprismsystem.savehalla.ui.shell.onButtonPress
import io.github.theprismsystem.savehalla.ui.status.focusedWhile
import io.github.theprismsystem.savehalla.ui.status.time
import io.github.theprismsystem.savehalla.ui.theme.Tokens

private const val WIDE_DP = 600
private const val PER_ROW = 3

/** The save of a game in the emulator [pkg], called [name], as it was when it had [hash]. */
data class SaveToChoose(
    val pkg: String,
    val name: String,
    val hash: String,
    val atMs: Long?,
)

/** A game whose emulators have different [saves], the one that changed last first. */
data class DifferentSaves(
    val path: String,
    val title: String,
    val saves: List<SaveToChoose>,
)

/**
 * Asks for each of [games] which save to continue with. The last one played is chosen until the player picks
 * another. [onAnswer] gets the package chosen for each path, or null to keep the saves separate.
 */
@Composable
fun WhichSavesScreen(
    games: List<DifferentSaves>,
    now: Long,
    onAnswer: (Map<String, String?>) -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onLater)
    var picks by rememberSaveable { mutableStateOf(emptyMap<String, String?>()) }
    val chosen = { game: DifferentSaves -> if (game.path in picks) picks[game.path] else game.saves.first().pkg }
    val answer = { onAnswer(games.associate { it.path to chosen(it) }) }
    val first = remember { FocusRequester() }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            // A opened this from the Status screen, and may still be held.
            .onButtonPress { key -> (key == Key.ButtonX).also { if (it) answer() } }
            // After a tap no save has the focus, and X would go nowhere.
            .focusedWhile(true)
            .safeDrawingPadding(),
    ) {
        val wide = maxWidth >= WIDE_DP.dp
        Column(Modifier.padding(start = if (wide) 40.dp else 16.dp, end = if (wide) 40.dp else 16.dp, top = 22.dp)) {
            LazyColumn(Modifier.weight(1f)) {
                item { Heading(games.size) }
                itemsIndexed(games, key = { _, game -> game.path }) { index, game ->
                    Game(
                        game,
                        chosen(game),
                        now,
                        wide,
                        first.takeIf { index == 0 },
                    ) {
                        picks = picks + (game.path to it)
                    }
                }
            }
            FlowRow(
                Modifier.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Button(answer) { Text(stringResource(R.string.saves_use)) }
                TextButton(onLater) { Text(stringResource(R.string.which_later), color = Tokens.TextSecondary) }
            }
            ButtonLegend(
                listOf(
                    LegendItem("A", stringResource(R.string.legend_select)),
                    LegendItem("X", stringResource(R.string.saves_use)),
                    LegendItem("B", stringResource(R.string.which_later)),
                ),
                null,
            )
        }
    }
    LaunchedEffect(Unit) { first.requestFocus() }
}

@Composable
private fun Heading(count: Int) =
    Column(Modifier.fillMaxWidth().bottomDivider().padding(bottom = 14.dp)) {
        Text(
            pluralStringResource(R.plurals.saves_title, count, count),
            style = MaterialTheme.typography.displaySmall,
            color = Tokens.Text,
        )
        Text(
            stringResource(R.string.saves_body),
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = Tokens.TextSecondary,
        )
    }

@Composable
private fun Game(
    game: DifferentSaves,
    chosen: String?,
    now: Long,
    wide: Boolean,
    first: FocusRequester?,
    onChoose: (String?) -> Unit,
) {
    val title = @Composable { modifier: Modifier ->
        Text(game.title, modifier, style = MaterialTheme.typography.labelLarge, color = Tokens.Text)
    }
    val saves = @Composable { modifier: Modifier ->
        FlowRow(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (wide) PER_ROW else 1,
        ) {
            game.saves.forEachIndexed { index, save ->
                val requester = first?.takeIf { index == 0 }
                val at = save.atMs?.let { time(it, now) }
                Choice(save.name, at, save.pkg == chosen, Modifier.weight(1f).focusOn(requester)) { onChoose(save.pkg) }
            }
            Choice(
                stringResource(R.string.saves_separate),
                null,
                chosen == null,
                Modifier.weight(1f),
            ) { onChoose(null) }
        }
    }
    if (wide) {
        Row(
            Modifier.fillMaxWidth().bottomDivider().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            title(Modifier.width(190.dp))
            saves(Modifier.weight(1f))
        }
    } else {
        Column(
            Modifier.fillMaxWidth().bottomDivider().padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            title(Modifier)
            saves(Modifier.fillMaxWidth())
        }
    }
}

private fun Modifier.focusOn(requester: FocusRequester?) = if (requester == null) this else focusRequester(requester)

@Composable
private fun Choice(
    name: String,
    detail: String?,
    chosen: Boolean,
    modifier: Modifier,
    onChoose: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ring = focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    Surface(
        selected = chosen,
        onClick = onChoose,
        modifier = modifier.semantics { role = Role.RadioButton },
        shape = RoundedCornerShape(8.dp),
        color = if (chosen) Tokens.Selected else Tokens.Ground,
        border =
            when {
                ring -> BorderStroke(2.dp, Tokens.Link)
                chosen -> BorderStroke(1.dp, Tokens.Primary)
                else -> BorderStroke(1.dp, Tokens.Outline)
            },
        interactionSource = interaction,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = Tokens.Text)
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Tokens.TextSecondary)
            }
        }
    }
}
