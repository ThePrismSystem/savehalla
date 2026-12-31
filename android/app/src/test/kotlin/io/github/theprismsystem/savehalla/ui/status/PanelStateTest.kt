package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.ui.input.key.Key
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.versions.CopyRow
import io.github.theprismsystem.savehalla.ui.versions.VersionRow
import io.github.theprismsystem.savehalla.ui.versions.VersionsMessage
import io.github.theprismsystem.savehalla.ui.versions.VersionsUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PanelStateTest {
    private fun row(
        title: String,
        kind: RowKind = RowKind.UPLOADED,
    ) = StatusRow("/g/$title", "a", title, "A", kind, 1, null)

    private val game = row("Kirby")
    private val restored = mutableListOf<OlderSave>()
    private var closed = 0
    private val panel =
        PanelState().also {
            it.onRestore = restored::add
            it.onClose = { closed++ }
        }
    private val versions = listOf(VersionRow(7, 70, null), VersionRow(5, 50, "Deck"))
    private val copy = CopyRow("copy", 40, null)

    private fun press(
        key: Key,
        row: StatusRow? = game,
    ): Boolean = panel.keys.press(key, down = true, row).also { panel.keys.press(key, down = false, row) }

    private fun openOlder() {
        panel.show(game, PanelPage.OLDER)
        panel.older = VersionsUiState("Kirby", versions, copies = listOf(copy))
    }

    @Test
    fun theMenuButtonOpensAndClosesTheDetails() {
        assertTrue(press(Key.ButtonStart))
        assertEquals(PanelPage.DETAILS, panel.pageOf(game))
        assertEquals(PanelPage.OVERVIEW, panel.pageOf(row("Other")))
        assertTrue(press(Key.DirectionDown))
        press(Key.ButtonStart)
        assertEquals(PanelPage.OVERVIEW, panel.pageOf(game))
    }

    @Test
    fun aQuestionHasNoDetails() {
        assertFalse(press(Key.ButtonStart, row("Kirby", RowKind.CONFLICT)))
        assertFalse(press(Key.ButtonStart, null))
        assertFalse(press(Key.ButtonA))
        assertFalse(press(Key.DirectionDown))
    }

    @Test
    fun theGamepadPicksASaveAndRestoresItAfterTheQuestion() {
        openOlder()
        press(Key.DirectionUp)
        assertEquals(0, panel.picked)
        repeat(5) { press(Key.DirectionDown) }
        assertEquals(2, panel.picked)
        press(Key.ButtonA)
        assertEquals(PanelPage.CONFIRM to OlderSave.Backup(copy), panel.pageOf(game) to panel.confirming)
        assertEquals(emptyList<OlderSave>(), restored)
        press(Key.ButtonB)
        assertEquals(PanelPage.OLDER, panel.pageOf(game))
        press(Key.DirectionUp)
        press(Key.ButtonA)
        press(Key.ButtonA)
        assertEquals(listOf<OlderSave>(OlderSave.InRomm(versions[1])), restored)
        assertEquals(PanelPage.OVERVIEW, panel.pageOf(game))
        assertEquals(0, closed)
    }

    /** Else letting go of the button would open the row under it. */
    @Test
    fun aButtonPressedHereIsAlsoLetGoHere() {
        openOlder()
        assertTrue(panel.keys.press(Key.DirectionCenter, down = true, game))
        assertTrue(panel.keys.press(Key.DirectionCenter, down = false, game))
        assertFalse(panel.keys.press(Key.DirectionCenter, down = false, game))
    }

    @Test
    fun theListsButtonsWaitWhileAPageIsOpen() {
        openOlder()
        assertTrue(press(Key.ButtonX))
        assertTrue(press(Key.ButtonY))
        assertTrue(press(Key.ButtonStart))
        assertFalse(press(Key.VolumeUp))
        // Held down, a direction goes on and a button does nothing more.
        assertTrue(panel.keys.press(Key.DirectionDown, down = true, game, repeats = true))
        assertTrue(panel.keys.press(Key.ButtonA, down = true, game, repeats = true))
        assertEquals(1, panel.picked)
        assertEquals(PanelPage.OLDER, panel.pageOf(game))
    }

    @Test
    fun onlyASaveThatIsThereCanBeAskedFor() {
        panel.show(game, PanelPage.OLDER)
        press(Key.ButtonA)
        assertEquals(PanelPage.OLDER, panel.pageOf(game))
        panel.older = VersionsUiState("Kirby", versions, VersionsMessage.Working)
        press(Key.ButtonA)
        assertEquals(PanelPage.OLDER, panel.pageOf(game))
        panel.older = VersionsUiState("Kirby", versions)
        panel.ask(1)
        // The list changed under the question.
        panel.older = VersionsUiState("Kirby", emptyList())
        panel.restore()
        assertEquals(PanelPage.OLDER, panel.pageOf(game))
        assertEquals(emptyList<OlderSave>(), restored)
    }

    @Test
    fun whatBecameOfARestoreShowsForItsGameUntilAnotherIsChosen() {
        openOlder()
        panel.ask(0)
        panel.restore()
        panel.older = VersionsUiState("Kirby", versions, VersionsMessage.Restored)
        assertEquals(VersionsMessage.Restored, panel.messageFor(game))
        assertNull(panel.messageFor(row("Other")))
        panel.chosen(game)
        assertEquals(0, closed)
        panel.chosen(row("Other"))
        assertEquals(1, closed)
        assertNull(panel.messageFor(game))
        panel.chosen(game)
        assertEquals(1, closed)
    }

    /** The keyboard went to Cancel, so Enter must not restore. */
    @Test
    fun enterPressesTheButtonThatHasTheFocus() {
        openOlder()
        panel.ask(0)
        panel.buttonFocused = true
        assertFalse(press(Key.Enter))
        assertEquals(PanelPage.CONFIRM, panel.pageOf(game))
        press(Key.ButtonA)
        assertEquals(1, restored.size)
        assertFalse(panel.buttonFocused)
    }

    @Test
    fun whatTheSyncAfterARestoreSaysTakesOver() {
        openOlder()
        panel.older = VersionsUiState("Kirby", versions, VersionsMessage.Restored)
        assertEquals(VersionsMessage.Restored, panel.messageFor(game.copy(kind = RowKind.DOWNLOADED, atMs = 2)))
        assertNull(panel.messageFor(game.copy(atMs = 3)))
        val failed = game.copy(kind = RowKind.FAILED, problem = "RomM is full")
        assertNull(panel.messageFor(failed))
        // It failed before the player tried this restore, whose own message counts.
        panel.show(failed, PanelPage.OLDER)
        panel.older = VersionsUiState("Kirby", versions, VersionsMessage.Unreachable)
        assertEquals(VersionsMessage.Unreachable, panel.messageFor(failed))
        assertNull(panel.messageFor(failed.copy(problem = "Another problem")))
    }
}
