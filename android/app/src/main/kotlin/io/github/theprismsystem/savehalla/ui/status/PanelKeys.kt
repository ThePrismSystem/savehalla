package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.ui.input.key.Key
import io.github.theprismsystem.savehalla.core.status.StatusRow

/** Works [panel] with the buttons of a gamepad. */
class PanelKeys(
    private val panel: PanelState,
) {
    private var held: Key? = null

    /**
     * What a press of [key] does while [row] is chosen, and whether it did anything. A button that goes [down]
     * here is also let go here, so its release doesn't open the row under it. Held down, a direction [repeats].
     */
    fun press(
        key: Key,
        down: Boolean,
        row: StatusRow?,
        repeats: Boolean = false,
    ): Boolean {
        val page = panel.pageOf(row)
        return when {
            !down -> (key == held).also { if (it) held = null }
            page == PanelPage.OVERVIEW -> !repeats && opens(key, row)
            // A keyboard can go to a button of the page, which Enter then presses.
            panel.buttonFocused && key in CLICKS -> false
            repeats && key !in STEPS -> true
            else -> inPage(key, page)
        }.also { if (it && down) held = key }
    }

    private fun opens(
        key: Key,
        row: StatusRow?,
    ): Boolean {
        if (row == null) return false
        val details = key in MENU && !row.kind.asks
        val use = key == Key.ButtonR1 && row.usable
        if (details) panel.show(row, PanelPage.DETAILS)
        if (use) panel.openUse(row)
        return details || use
    }

    private fun inPage(
        key: Key,
        page: PanelPage,
    ): Boolean {
        when (key) {
            in BACK -> panel.back()
            in STEPS -> panel.move(STEPS.getValue(key))
            in ACCEPT -> accept(page)
            in MENU -> if (page == PanelPage.DETAILS) panel.back()
            in IDLE -> if (page == PanelPage.USE && key == Key.ButtonX) panel.use.copy()
            else -> return false
        }
        return true
    }

    private fun accept(page: PanelPage) {
        when (page) {
            PanelPage.OLDER -> panel.ask(panel.picked)
            PanelPage.CONFIRM -> panel.restore()
            PanelPage.USE -> panel.use.accept()
            else -> Unit
        }
    }

    private companion object {
        val MENU = setOf(Key.ButtonStart, Key.Menu)
        val BACK = setOf(Key.ButtonB, Key.Back, Key.Escape)
        val STEPS = mapOf(Key.DirectionUp to -1, Key.DirectionDown to 1)
        val CLICKS = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter)
        val ACCEPT = CLICKS + Key.ButtonA

        /** Buttons that would work the list behind an open page. */
        val IDLE = setOf(Key.ButtonX, Key.ButtonY, Key.ButtonR1, Key.DirectionLeft, Key.DirectionRight)
    }
}
