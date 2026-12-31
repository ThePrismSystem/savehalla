package io.github.theprismsystem.savehalla.ui.share

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.ShareTarget
import io.github.theprismsystem.savehalla.core.status.StatusRow

/** An emulator that can use the save, called [name]. [atMs] is when its own save changed. */
data class UseRow(
    val pkg: String,
    val name: String,
    val has: ShareTarget.Has,
    val atMs: Long? = null,
    /** What became of the copy the player asked for. */
    val outcome: CopyOutcome? = null,
)

/** One game's save in the emulator called [from], and the emulators that can use it. */
data class UseUiState(
    val from: String,
    val atMs: Long?,
    val rows: List<UseRow>,
    /** SaveHalla keeps the saves of the game the same. */
    val same: Boolean = false,
    val working: Boolean = false,
    /** The save couldn't be read when the player turned that on, as its emulator is open. */
    val sourceOpen: Boolean = false,
)

/** The page where the player copies a game's save to other emulators, and what the gamepad does on it. */
@Stable
class UsePanel {
    var state by mutableStateOf<UseUiState?>(null)

    /** The emulators the player took out of the copy. */
    private var left by mutableStateOf(emptySet<String>())

    /** The place of the one the gamepad is on in the rows of [state]. The one after them is the switch. */
    var picked by mutableIntStateOf(0)
        private set

    var onOpen: (StatusRow) -> Unit = {}
    var onCopy: (List<String>) -> Unit = {}
    var onKeepSame: (Boolean) -> Unit = {}

    /** The emulators the copy goes to. */
    val chosen: List<String>
        get() =
            state
                ?.takeUnless { it.same }
                ?.rows
                .orEmpty()
                .filter { it.has != ShareTarget.Has.SAME_SAVE && it.pkg !in left }
                .map { it.pkg }

    /** Whether the gamepad is on the switch. While the saves are kept the same, there is nothing else to choose. */
    val onSwitch: Boolean get() = state?.let { it.same || picked >= it.rows.size } == true

    fun open(row: StatusRow) {
        left = emptySet()
        picked = 0
        state = null
        onOpen(row)
    }

    fun toggle(pkg: String) {
        left = if (pkg in left) left - pkg else left + pkg
    }

    fun move(by: Int) {
        picked = (picked + by).coerceIn(0, state?.rows.orEmpty().size)
    }

    /** Does what A does where the gamepad is. */
    fun accept() {
        val now = state ?: return
        when {
            now.working -> Unit
            onSwitch -> onKeepSame(!now.same)
            else -> toggle(now.rows[picked].pkg)
        }
    }

    fun copy() {
        val to = chosen
        if (state?.working == false && to.isNotEmpty()) onCopy(to)
    }
}
