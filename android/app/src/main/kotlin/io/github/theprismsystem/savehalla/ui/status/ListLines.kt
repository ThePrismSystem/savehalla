package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import io.github.theprismsystem.savehalla.core.status.StatusFilter
import io.github.theprismsystem.savehalla.core.status.StatusList
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.shell.GroupsState
import io.github.theprismsystem.savehalla.ui.shell.rememberGroups

/** What the player can open and close in the list, and the line of it that has the focus. */
internal class ListLines(
    val problems: ProblemsState,
    val consoles: GroupsState,
    row: MutableState<StatusRow?>,
) {
    /** The game that has the focus. */
    var row by row
        private set

    fun onFocus(
        game: StatusRow,
        has: Boolean,
    ) {
        if (has) {
            row = game
        } else if (row?.key == game.key) {
            row = null
        }
    }

    /** Opens the line that has the focus, or closes it. False when none has it. */
    private fun open(onOpen: (StatusRow) -> Unit): Boolean {
        val problem = problems.focused
        val console = consoles.focused
        val game = row
        when {
            problem != null -> if (problem == 0) problems.toggle()
            console != null -> consoles.toggle(console)
            game != null -> onOpen(game)
            else -> return false
        }
        return true
    }

    /** A opens the line that has the focus, or closes it. False for the buttons that do nothing here. */
    fun press(
        key: Key,
        onOpen: (StatusRow) -> Unit,
    ): Boolean = key == Key.ButtonA && open(onOpen)
}

@Composable
internal fun rememberLines(
    failures: List<String>,
    shown: StatusList,
    filter: StatusFilter,
    query: String,
): ListLines {
    val looking = "$filter:${query.trim()}".takeIf { it != "${StatusFilter.ALL}:" }
    val problems = rememberProblems(failures)
    val consoles = rememberGroups(shown.opensAll, looking)
    val row = remember { mutableStateOf<StatusRow?>(null) }
    return remember(problems, consoles) { ListLines(problems, consoles, row) }
}
