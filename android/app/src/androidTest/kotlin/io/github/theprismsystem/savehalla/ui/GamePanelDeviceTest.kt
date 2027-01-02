package io.github.theprismsystem.savehalla.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.CardSave
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.ShareTarget
import io.github.theprismsystem.savehalla.core.status.GameDetails
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.SaveTimes
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.ui.share.KEEP_SAME_TAG
import io.github.theprismsystem.savehalla.ui.share.UseRow
import io.github.theprismsystem.savehalla.ui.share.UseUiState
import io.github.theprismsystem.savehalla.ui.shell.LEGEND_TAG
import io.github.theprismsystem.savehalla.ui.status.OlderSave
import io.github.theprismsystem.savehalla.ui.status.PanelPage
import io.github.theprismsystem.savehalla.ui.status.PanelState
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.status.StatusUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import io.github.theprismsystem.savehalla.ui.versions.CopyRow
import io.github.theprismsystem.savehalla.ui.versions.VersionRow
import io.github.theprismsystem.savehalla.ui.versions.VersionsMessage
import io.github.theprismsystem.savehalla.ui.versions.VersionsUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** The chosen game's panel and the pages it opens. */
@RunWith(AndroidJUnit4::class)
class GamePanelDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = 1_766_400_000_000L
    private val restored = mutableListOf<OlderSave>()
    private var cores = 0
    private val changed = mutableListOf<String>()
    private val panel = PanelState().also { it.onRestore = restored::add }
    private val row =
        StatusRow("/storage/emulated/0/roms/Quest.gba", "a", "Quest", "RetroArch", RowKind.UPLOADED, now, null)
            .copy(matchedBy = MatchedBy.HASH, console = "Game Boy Advance")
    private val versions = listOf(VersionRow(7, now, "Living room"), VersionRow(5, now - 100_000_000, null))

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun show(
        row: StatusRow = this.row,
        details: GameDetails = GameDetails(synced = true),
        pulls: Boolean = false,
    ) = rule.setContent {
        SaveHallaTheme {
            StatusScreen(
                StatusUiState(
                    Summary.AllInRomm,
                    emptyList(),
                    listOf(row),
                    mapOf(row.key to details),
                    false,
                    now,
                    now,
                    pulls = pulls,
                ),
                StatusActions(
                    onPickCore = { cores++ },
                    onMoveSave = { changed += "save" },
                    onForgetCore = { changed += "core" },
                    onOlderSaves = { panel.show(it, PanelPage.OLDER) },
                    panel = panel,
                ),
            )
        }
    }

    private fun button(id: Int) = rule.onNode(hasText(text(id)) and hasClickAction())

    private fun tap(id: Int) {
        val matcher = hasText(text(id)) and hasClickAction()
        val scrolls = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        if (rule.onAllNodes(matcher and hasAnyAncestor(scrolls)).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(matcher).performScrollTo()
        }
        rule.onNode(matcher).performClick()
    }

    private fun press(key: Key) = rule.onRoot().performKeyInput { pressKey(key) }

    private fun sees(
        text: String,
        substring: Boolean = false,
    ) = rule.onNodeWithText(text, substring = substring).performScrollTo().assertIsDisplayed()

    private fun inLegend(id: Int) = rule.onNode(hasText(text(id), true) and hasAnyAncestor(hasTestTag(LEGEND_TAG)))

    @Test
    fun aSaveStateWithoutASaveShowsOnBothSides() {
        val state = SaveTimes(stateAtMs = now, stateSlot = 0)
        show(details = GameDetails(state, state, kept = 0, synced = true))
        assertEquals(2, rule.onAllNodesWithText(text(R.string.slot_state_in, 0)).fetchSemanticsNodes().size)
        assertEquals(2, rule.onAllNodesWithText(text(R.string.slot_none)).fetchSemanticsNodes().size)
        sees(text(R.string.detail_synced_state))
    }

    @Test
    fun theDetailsSayWhereTheSaveIs() {
        show(
            details =
                GameDetails(
                    savePlaces = listOf("SD card/saves/Quest.srm"),
                    statePlaces = listOf("SD card/states/Quest.state"),
                    slot = "Thor",
                    emulatorVersion = "1.21",
                    core = "mgba",
                    lastSyncMs = now,
                    synced = true,
                ),
        )
        tap(R.string.action_details)
        listOf("SD card/saves/Quest.srm", "SD card/states/Quest.state", "Internal storage/roms/Quest.gba")
            .forEach { sees(it) }
        listOf(text(R.string.found_by_file), "RetroArch 1.21", "mgba", "Thor").forEach { sees(it) }
        sees(text(R.string.details_sent, "").removePrefix("."), substring = true)
        inLegend(R.string.action_back).assertIsDisplayed()
        inLegend(R.string.action_upload_now).assertDoesNotExist()
        rule.onNode(hasContentDescription(text(R.string.action_back))).performClick()
        button(R.string.action_details).assertExists()
    }

    @Test
    fun aSaveOnlyInRommSaysHowToGetIt() {
        show(row.copy(kind = RowKind.ONLY_IN_ROMM, atMs = null), GameDetails(romm = SaveTimes(now), kept = 1))
        sees(text(R.string.detail_away))
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.slot_save_kept, 1, 1)).assertExists()
        button(R.string.action_upload_now).assertDoesNotExist()
        button(R.string.action_older_saves).assertExists()
    }

    @Test
    fun aSaveOnlyInRommAsksForTheCoreFirst() {
        show(row.copy(kind = RowKind.ONLY_IN_ROMM, atMs = null, candidates = 2), GameDetails(kept = 1))
        sees(text(R.string.detail_away_core))
        tap(R.string.action_choose_core)
        assertEquals(1, cores)
    }

    @Test
    fun wrongAnswersCanBeChanged() {
        show(
            row.copy(cardSaves = listOf(CardSave("ra", "genesis_plus_gx", "segacd", "LUNAR")), coreAnswered = true),
            GameDetails(),
        )
        tap(R.string.action_move_save)
        tap(R.string.action_forget_core)
        assertEquals(listOf("save", "core"), changed)
    }

    @Test
    fun anUnreadableSaveAndTwoWaySyncSaySo() {
        val away = row.copy(kind = RowKind.ONLY_IN_ROMM, atMs = null)
        show(away, GameDetails(), pulls = true)
        sees(text(R.string.detail_away_two_way))
        rule.onNodeWithText(text(R.string.slot_in_romm)).assertExists()
    }

    @Test
    fun aWaitingSaveGivesTheReason() {
        show(row.copy(kind = RowKind.QUEUED, atMs = null, problem = "The folder is gone"), GameDetails())
        sees(text(R.string.detail_stopped, "RetroArch"))
        sees("The folder is gone")
        rule.onNodeWithText(text(R.string.slot_unread)).assertExists()
    }

    @Test
    fun restoreAsksFirstAndShowsTheResult() {
        show()
        tap(R.string.action_older_saves)
        rule.runOnIdle { panel.older = VersionsUiState("Quest", versions, copies = listOf(CopyRow("c", now, 2))) }
        sees(text(R.string.versions_from_newest, "Living room"))
        sees(text(R.string.versions_from, text(R.string.this_device_inline)))
        sees(text(R.string.slot_state_in, 2))
        rule.onAllNodesWithText(text(R.string.versions_restore))[1].performScrollTo().performClick()
        sees(text(R.string.versions_confirm_body))
        assertEquals(emptyList<OlderSave>(), restored)
        button(R.string.versions_restore).performClick()
        assertEquals(listOf<OlderSave>(OlderSave.InRomm(versions[1])), restored)
        rule.runOnIdle { panel.older = VersionsUiState("Quest", versions, VersionsMessage.Restored) }
        sees(text(R.string.versions_restored))
        rule.runOnIdle { panel.older = VersionsUiState("Quest", versions, VersionsMessage.Running("RetroArch")) }
        sees(text(R.string.versions_running, "RetroArch"))
    }

    @Test
    fun aBackupIsAskedForInItsOwnWords() {
        show()
        rule.runOnIdle {
            panel.show(row, PanelPage.OLDER)
            panel.older =
                VersionsUiState("Quest", emptyList(), VersionsMessage.Unreachable, listOf(CopyRow("c", now, null)))
        }
        sees(text(R.string.versions_unreachable))
        sees(text(R.string.versions_copies_title))
        tap(R.string.versions_restore)
        sees(text(R.string.versions_confirm_copy_body))
        tap(R.string.action_cancel)
        sees(text(R.string.versions_copies_title))
    }

    @Test
    fun aGameWithoutOlderSavesSaysSo() {
        show()
        rule.runOnIdle {
            panel.show(row, PanelPage.OLDER)
            panel.older = VersionsUiState("Quest", emptyList())
        }
        sees(text(R.string.versions_empty))
        inLegend(R.string.versions_restore).assertDoesNotExist()
    }

    /** A tap leaves no row with the focus. */
    @Test
    fun theGamepadGoesOnAfterATap() {
        show()
        tap(R.string.action_older_saves)
        rule.runOnIdle { panel.older = VersionsUiState("Quest", versions) }
        rule.waitForIdle()
        press(Key.DirectionDown)
        rule.runOnIdle { assertEquals(1, panel.picked) }
        press(Key.ButtonA)
        rule.runOnIdle { assertEquals(PanelPage.CONFIRM, panel.pageOf(row)) }
    }

    @Test
    fun theGamepadWorksTheOlderSaves() {
        show()
        press(Key.ButtonStart)
        rule.onNodeWithText(text(R.string.details_file)).assertExists()
        press(Key.ButtonB)
        rule.runOnIdle {
            panel.show(row, PanelPage.OLDER)
            panel.older = VersionsUiState("Quest", versions)
        }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        sees(text(R.string.versions_confirm_body))
        press(Key.DirectionCenter)
        rule.runOnIdle { assertEquals(listOf<OlderSave>(OlderSave.InRomm(versions[1])), restored) }
        // Letting go of the button doesn't open the older saves again.
        rule.runOnIdle { assertEquals(PanelPage.OVERVIEW, panel.pageOf(row)) }
    }

    private val copied = mutableListOf<List<String>>()

    private fun openUse(state: UseUiState) {
        panel.use.onCopy = copied::add
        show(row.copy(usable = true))
        tap(R.string.action_use)
        rule.runOnIdle { panel.use.state = state }
    }

    private val others =
        listOf(
            UseRow("org.arms", "ARMSX1", ShareTarget.Has.NO_SAVE),
            UseRow("org.retro", "RetroArch", ShareTarget.Has.OWN_SAVE, now - 100_000_000),
        )

    @Test
    fun aSaveIsCopiedToTheChosenEmulators() {
        openUse(UseUiState("DuckStation", now, others))
        sees(text(R.string.use_starts))
        sees(text(R.string.use_replaces))
        // An emulator with a save of its own loses it, so the player has to add that one.
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.use_copy_to, 1, 1)).performClick()
        rule.onNode(hasText("RetroArch") and isToggleable()).performScrollTo().performClick()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.use_copy_to, 2, 2)).performClick()
        assertEquals(listOf(listOf("org.arms"), listOf("org.arms", "org.retro")), copied)
        rule.runOnIdle {
            panel.use.state =
                UseUiState(
                    "DuckStation",
                    now,
                    listOf(
                        others[0].copy(has = ShareTarget.Has.SAME_SAVE, outcome = CopyOutcome.Copied),
                        others[1].copy(outcome = CopyOutcome.Open),
                    ),
                )
        }
        sees(text(R.string.use_has))
        sees(text(R.string.use_open, "RetroArch"))
    }

    @Test
    fun theSwitchKeepsTheSavesTheSame() {
        val kept = mutableListOf<Boolean>()
        panel.use.onKeepSame = kept::add
        openUse(UseUiState("DuckStation", now, others))
        rule.onNodeWithTag(KEEP_SAME_TAG).performScrollTo().performClick()
        assertEquals(listOf(true), kept)
        rule.runOnIdle { panel.use.state = UseUiState("DuckStation", now, others, same = true) }
        sees(text(R.string.use_same_body))
        rule.onNodeWithText(text(R.string.use_copy), substring = true).assertDoesNotExist()
        rule.onNodeWithTag(KEEP_SAME_TAG).performScrollTo().assertIsOn()
    }

    @Test
    fun r1OpensThePage() {
        show(row.copy(usable = true))
        press(Key.ButtonR1)
        rule.waitForIdle()
        assertEquals(PanelPage.USE, panel.pageOf(row))
    }
}
