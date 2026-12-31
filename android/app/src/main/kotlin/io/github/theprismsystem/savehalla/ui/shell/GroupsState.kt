package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** Which groups of a list are open: all of them [atFirst] or none, but for those the player opened or closed. */
internal class GroupsState(
    private val atFirst: Boolean,
    chosen: MutableState<Map<String, Boolean>>,
    focus: MutableState<String?>,
) {
    private var chosen by chosen

    /** The group whose header has the focus. */
    var focused by focus
        private set

    fun isOpen(name: String): Boolean = chosen[name] ?: atFirst

    fun toggle(name: String) {
        chosen = chosen + (name to !isOpen(name))
    }

    fun onFocus(
        name: String,
        has: Boolean,
    ) {
        if (has) {
            focused = name
        } else if (focused == name) {
            focused = null
        }
    }
}

/** [looking] is what the player looks for, if anything. Each search starts with its groups as they are at first. */
@Composable
internal fun rememberGroups(
    atFirst: Boolean,
    looking: String?,
): GroupsState {
    val browsed = rememberSaveable { mutableStateOf(emptyMap<String, Boolean>()) }
    val found = rememberSaveable(looking) { mutableStateOf(emptyMap<String, Boolean>()) }
    val focus = remember { mutableStateOf<String?>(null) }
    val chosen = if (looking == null) browsed else found
    return remember(atFirst, chosen) { GroupsState(atFirst, chosen, focus) }
}
