package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.ui.input.key.Key
import io.github.theprismsystem.savehalla.core.share.ShareTarget
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.share.UseRow
import io.github.theprismsystem.savehalla.ui.share.UseUiState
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
    fun thePageOfCopiesStaysOpenWhenTheGameGetsOneRow() {
        val merged = game.copy(pkg = "b", sharesSave = true)
        panel.show(game, PanelPage.USE)
        panel.chosen(merged)
        assertEquals(PanelPage.USE, panel.pageOf(merged))
        assertEquals(PanelPage.OVERVIEW, panel.pageOf(merged.copy(sharesSave = false)))
        panel.show(game, PanelPage.DETAILS)
        assertEquals(PanelPage.OVERVIEW, panel.pageOf(merged))
        panel.show(game, PanelPage.USE)
        panel.chosen(row("Other"))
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

    private val usable = game.copy(usable = true)
    private val copied = mutableListOf<List<String>>()
    private val kept = mutableListOf<Boolean>()

    private fun openUse(vararg has: ShareTarget.Has) {
        panel.use.onCopy = copied::add
        panel.use.onKeepSame = kept::add
        press(Key.ButtonR1, usable)
        panel.use.state =
            UseUiState("A", 5, has.mapIndexed { index, one -> UseRow("org.$index", "Emulator $index", one) })
    }

    @Test
    fun r1OpensThePageOnlyForASaveOthersCanUse() {
        assertFalse(press(Key.ButtonR1))
        assertFalse(press(Key.ButtonR1, null))
        val asked = mutableListOf<StatusRow>()
        panel.use.onOpen = asked::add
        assertTrue(press(Key.ButtonR1, usable))
        assertEquals(PanelPage.USE, panel.pageOf(usable))
        assertEquals(listOf(usable), asked)
        // Until the page knows the emulators, nothing can be copied.
        press(Key.ButtonA, usable)
        press(Key.ButtonX, usable)
        press(Key.ButtonB, usable)
        assertEquals(PanelPage.OVERVIEW, panel.pageOf(usable))
        assertEquals(1, closed)
    }

    @Test
    fun withoutOtherEmulatorsNothingCanBeTurnedOn() {
        openUse()
        press(Key.ButtonA, usable)
        press(Key.ButtonX, usable)
        assertTrue(kept.isEmpty() && copied.isEmpty())
    }

    @Test
    fun aSelectsAndXCopies() {
        openUse(ShareTarget.Has.NO_SAVE, ShareTarget.Has.OWN_SAVE, ShareTarget.Has.SAME_SAVE)
        // A save of the emulator's own is only replaced when the player says so.
        assertEquals(listOf("org.0"), panel.use.chosen)
        press(Key.ButtonX, usable)
        assertEquals(listOf(listOf("org.0")), copied)
        press(Key.DirectionDown, usable)
        press(Key.ButtonA, usable)
        assertEquals(listOf("org.0", "org.1"), panel.use.chosen)
        press(Key.DirectionUp, usable)
        press(Key.ButtonA, usable)
        press(Key.DirectionDown, usable)
        press(Key.ButtonA, usable)
        press(Key.ButtonX, usable)
        assertEquals(1, copied.size)
    }

    @Test
    fun theLastLineKeepsTheSavesTheSame() {
        openUse(ShareTarget.Has.OWN_SAVE)
        repeat(4) { press(Key.DirectionDown, usable) }
        assertTrue(panel.use.onSwitch)
        press(Key.ButtonA, usable)
        val state = checkNotNull(panel.use.state)
        panel.use.state = state.copy(working = true)
        press(Key.ButtonA, usable)
        press(Key.ButtonX, usable)
        panel.use.state = state.copy(same = true)
        repeat(4) { press(Key.DirectionUp, usable) }
        press(Key.ButtonA, usable)
        press(Key.ButtonX, usable)
        assertEquals(listOf(true, false), kept)
        assertEquals(emptyList(), copied)
    }
}
