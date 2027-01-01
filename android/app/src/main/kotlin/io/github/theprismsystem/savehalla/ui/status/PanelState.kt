package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.share.UsePanel
import io.github.theprismsystem.savehalla.ui.versions.CopyRow
import io.github.theprismsystem.savehalla.ui.versions.VersionRow
import io.github.theprismsystem.savehalla.ui.versions.VersionsMessage
import io.github.theprismsystem.savehalla.ui.versions.VersionsUiState

enum class PanelPage { OVERVIEW, DETAILS, OLDER, CONFIRM, USE }

/** A save the player can put back: one of RomM's versions, or a backup on this device. */
sealed interface OlderSave {
    data class InRomm(
        val row: VersionRow,
    ) : OlderSave

    data class Backup(
        val row: CopyRow,
    ) : OlderSave
}

/**
 * What the panel of the chosen game shows, on the second screen or beside the list. While a page other than the
 * overview is open, the gamepad works the panel and the list waits.
 */
@Stable
class PanelState {
    private var open by mutableStateOf(PanelPage.OVERVIEW)

    /** The [StatusRow.key] of the game the open page is about. */
    private var about by mutableStateOf<String?>(null)

    /** That game's row when the page opened. */
    private var before: StatusRow? = null

    /** What A does while a line of the list that isn't a game has the focus. The game stays in the panel. */
    var line by mutableStateOf<LineAction?>(null)

    /** A button in the panel has the focus, so that Enter is for the button. */
    var buttonFocused = false

    /** The game's older saves once a page asked for them. */
    var older by mutableStateOf<VersionsUiState?>(null)

    /** The place in [saves] of the one the gamepad is on. */
    var picked by mutableIntStateOf(0)
        private set

    /** Where the open page is scrolled to. */
    var scroll by mutableStateOf(ScrollState(0))
        private set

    /** The page that copies the save to other emulators. */
    val use = UsePanel()

    /** The gamepad's part of it. */
    val keys = PanelKeys(this)

    /** Puts a save back. */
    var onRestore: (OlderSave) -> Unit = {}

    /** The older saves are no longer looked at. */
    var onClose: () -> Unit = {}

    val saves: List<OlderSave>
        get() = older?.rows.orEmpty().map(OlderSave::InRomm) + older?.copies.orEmpty().map(OlderSave::Backup)

    /** A list that changed under the question has no save to restore any more. */
    val confirming: OlderSave? get() = saves.getOrNull(picked)

    val restoring: Boolean get() = older?.message == VersionsMessage.Working

    fun pageOf(row: StatusRow?): PanelPage = if (row?.isAbout(about, open) == true) open else PanelPage.OVERVIEW

    /** What became of the last restore of [row]'s game, until its sync has more to tell. */
    fun messageFor(row: StatusRow): VersionsMessage? =
        older?.message?.takeIf {
            row.key == about &&
                !row.overtakes(it, before)
        }

    fun show(
        row: StatusRow,
        page: PanelPage,
    ) {
        about = row.key
        before = row
        turnTo(page)
        picked = 0
    }

    private fun turnTo(page: PanelPage) {
        open = page
        buttonFocused = false
        scroll = ScrollState(0)
    }

    /** Asks whether to put back the save at [index]. */
    fun ask(index: Int) {
        if (restoring || index !in saves.indices) return
        picked = index
        turnTo(PanelPage.CONFIRM)
    }

    fun restore() {
        val save = confirming ?: return back()
        turnTo(PanelPage.OVERVIEW)
        onRestore(save)
    }

    fun back() {
        if (open == PanelPage.CONFIRM) {
            turnTo(PanelPage.OLDER)
        } else {
            close()
        }
    }

    fun close() {
        turnTo(PanelPage.OVERVIEW)
        about = null
        older = null
        use.state = null
        onClose()
    }

    /** The player chose [row] in the list. A page about another game closes. */
    fun chosen(row: StatusRow) {
        if (about != null && !row.isAbout(about, open)) close()
    }

    /** Goes [by] saves down the list, or scrolls a page by as many steps. */
    fun move(by: Int) {
        when (open) {
            PanelPage.OLDER -> picked = (picked + by).coerceIn(0, maxOf(saves.lastIndex, 0))
            PanelPage.USE -> use.move(by)
            else -> scroll.dispatchRawDelta(by * STEP_PX)
        }
    }

    private companion object {
        const val STEP_PX = 120f
    }
}

/** Opens the page that copies the save of [row] to other emulators. */
internal fun PanelState.openUse(row: StatusRow) {
    show(row, PanelPage.USE)
    use.open(row)
}

/**
 * Whether the open [page], about the game with [key], is about this row. A game whose saves were made the same on
 * that page gets one row for its emulators, with another key.
 */
private fun StatusRow.isAbout(
    key: String?,
    page: PanelPage,
): Boolean = this.key == key || (page == PanelPage.USE && key != null && replaces(key))

/** Whether this row tells more than [message], which came after a restore that began at [before]. */
private fun StatusRow.overtakes(
    message: VersionsMessage,
    before: StatusRow?,
): Boolean =
    when (kind) {
        RowKind.FAILED -> before?.kind != RowKind.FAILED || before.problem != problem
        RowKind.UPLOADED -> message == VersionsMessage.Restored && before?.atMs != atMs
        else -> false
    }
