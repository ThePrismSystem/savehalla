package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import io.github.theprismsystem.savehalla.core.status.ConsoleGroup
import io.github.theprismsystem.savehalla.core.status.StatusFilter
import io.github.theprismsystem.savehalla.core.status.StatusList
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.shell.GroupsState
import io.github.theprismsystem.savehalla.ui.shell.rememberGroups

/** What the player can open and close in the list, and the line of it that has the focus. */
internal class ListLines(
    val problems: ProblemsState,
    val consoles: GroupsState,
    private val shown: StatusList,
    row: MutableState<StatusRow?>,
    jump: MutableState<String?>,
) {
    /** The game that has the focus. */
    var row by row
        private set

    /** The console whose line is about to get the focus. */
    var jumpTo by jump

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

    /** What the buttons of a gamepad do in the list. False for those that do nothing here. */
    fun press(
        key: Key,
        onOpen: (StatusRow) -> Unit,
    ): Boolean =
        when (key) {
            Key.ButtonA -> open(onOpen)
            Key.ButtonL1 -> true.also { jump(-1) }
            Key.ButtonR1 -> true.also { jump(1) }
            else -> false
        }

    /** Goes to the console [by] places after the one with the focus. */
    private fun jump(by: Int) {
        val names = shown.consoles.map { it.name }
        val now =
            shown.consoles.indexOfFirst {
                it.name == consoles.focused ||
                    it.rows.any { game -> game.key == row?.key }
            }
        names.getOrNull(now + by)?.let { jumpTo = it }
    }

    /** Where the line of console [name] is in the list. */
    fun placeOf(name: String): Int {
        val before = shown.consoles.takeWhile { it.name != name }
        val sections = listOf(shown.asking, shown.failed, shown.recent).filter { it.isNotEmpty() }
        return problems.items + sections.sumOf { it.size + 1 } +
            before.sumOf { group -> 1 + group.headings + if (consoles.isOpen(group.name)) group.rows.size else 0 } +
            (shown.consoles.getOrNull(before.size)?.headings ?: 0)
    }

    private val ConsoleGroup.headings: Int get() = if (heading == null) 0 else 1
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
    val jump = remember { mutableStateOf<String?>(null) }
    return remember(problems, consoles, shown) { ListLines(problems, consoles, shown, row, jump) }
}
