package io.github.theprismsystem.savehalla.ui

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.ui.conflict.CONFLICT_TAG
import io.github.theprismsystem.savehalla.ui.conflict.ConflictScreen
import io.github.theprismsystem.savehalla.ui.conflict.ConflictUiState
import io.github.theprismsystem.savehalla.ui.launch.LaunchGameUi
import io.github.theprismsystem.savehalla.ui.launch.LaunchPopupContent
import io.github.theprismsystem.savehalla.ui.launch.LaunchUi
import io.github.theprismsystem.savehalla.ui.status.NeedsAnswer
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.status.StatusUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class ConflictScreenDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val now = 1_766_400_000_000L
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun text(id: Int) = context.getString(id)

    private fun show(
        state: ConflictUiState =
            ConflictUiState(
                Conflict(KIRBY.game.path, 1, DOLPHIN),
                "Kirby Air Ride",
                null,
                now - 60_000,
                now - 120_000,
                "Odin",
                "Dolphin",
            ),
        width: Dp = Dp.Unspecified,
    ): Pair<MutableList<Choice>, MutableList<Unit>> {
        val answers = mutableListOf<Choice>()
        val later = mutableListOf<Unit>()
        rule.setContent {
            SaveHallaTheme {
                Box(Modifier.width(width)) { ConflictScreen(state, now, { answers += it }, { later += Unit }) }
            }
        }
        return answers to later
    }

    /** A row of the status list, not the focus panel's copy of its line. */
    private fun statusRow(line: String) = rule.onNode(hasText(line) and SemanticsMatcher.keyIsDefined(NeedsAnswer))

    @Test
    fun conflictShowsBothSides() {
        show()
        rule.onNodeWithText(text(R.string.conflict_title)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.conflict_body, "Kirby Air Ride")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.this_device)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.romm)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.save_played_in, "Dolphin")).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.save_uploaded_from, "Odin")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.save_upload_date_note)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.conflict_note)).assertIsDisplayed()
    }

    @Test
    fun aSaveFromAnotherEmulatorHereNamesIt() {
        val conflict = Conflict(KIRBY.game.path, 1, DOLPHIN)
        show(ConflictUiState(conflict, "Kirby Air Ride", null, now, now, null, "Peanuts", "Asterwake"))
        rule.onNodeWithText(context.getString(R.string.save_played_in, "Peanuts")).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.save_played_in, "Asterwake")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.save_upload_date_note)).assertDoesNotExist()
    }

    @Test
    fun aSavePlayedOnAnotherDeviceNamesBoth() {
        val conflict = Conflict(KIRBY.game.path, 1, DOLPHIN)
        show(ConflictUiState(conflict, "Kirby Air Ride", null, now, now, "Odin", "Dolphin", "Dolphin"))
        rule.onNodeWithText(context.getString(R.string.save_played_on, "Dolphin", "Odin")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.save_upload_date_note)).assertDoesNotExist()
    }

    @Test
    fun stateConflictNamesItsSlot() {
        show(
            ConflictUiState(
                Conflict(KIRBY.game.path, 1, DOLPHIN, slot = 2, statePath = "StateSaves/GKYE01.s02"),
                "Kirby Air Ride",
                2,
                now - 60_000,
                now - 120_000,
                null,
                "Dolphin",
            ),
        )
        rule.onNodeWithText(context.getString(R.string.conflict_state_body, "Kirby Air Ride", 2)).assertIsDisplayed()
        // RomM keeps no older versions of a state.
        rule.onNodeWithText(text(R.string.conflict_state_note)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(text(R.string.conflict_note)).assertDoesNotExist()
    }

    @Test
    fun keepRommsCallsBackWithTheChoice() {
        val (answers, _) = show()
        rule.onNode(hasText(text(R.string.conflict_keep_romm)) and hasClickAction()).performClick()
        rule.runOnIdle { assertEquals(listOf(Choice.KEEP_ROMM), answers) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun gamepadButtonsAnswer() {
        val (answers, later) = show()
        val screen = rule.onNodeWithTag(CONFLICT_TAG).assertIsFocused()
        screen.performKeyInput { pressKey(Key.ButtonB) }
        screen.performKeyInput { pressKey(Key.ButtonA) }
        screen.performKeyInput { pressKey(Key.ButtonX) }
        rule.runOnIdle {
            assertEquals(listOf(Choice.KEEP_DEVICE, Choice.KEEP_ROMM), answers)
            assertEquals(1, later.size)
        }
    }

    /** Sent as Android sends them, as only a real direction key ends the touch mode, in which no button has the focus. */
    @Test
    fun aGivesTheAnswerThatTheDirectionsWentTo() {
        val (answers, later) = show()
        val keys = InstrumentationRegistry.getInstrumentation()
        val keepDevice = rule.onNode(hasText(text(R.string.conflict_keep_device)) and hasClickAction())
        rule.onNodeWithText("A ${text(R.string.conflict_keep_romm)}").assertIsDisplayed()
        // The first one enters the answers. On a narrow screen they are under each other.
        listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN).forEach {
            val there = keepDevice.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true
            if (!there) keys.sendKeyDownUpSync(it)
            rule.waitForIdle()
        }
        keepDevice.assertIsFocused()
        rule.onNodeWithText("A ${text(R.string.conflict_keep_device)}").assertIsDisplayed()
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_BUTTON_A)
        rule.runOnIdle {
            assertEquals(listOf(Choice.KEEP_DEVICE), answers)
            assertEquals(0, later.size)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun heldButtonAnswersOnce() {
        val (answers, _) = show()
        rule.onNodeWithTag(CONFLICT_TAG).performKeyInput {
            keyDown(Key.ButtonA)
            // Long enough for the button to repeat, as when it's still held from opening the question.
            advanceEventTime(HELD_MS)
            keyUp(Key.ButtonA)
        }
        rule.runOnIdle { assertEquals(listOf(Choice.KEEP_ROMM), answers) }
    }

    @Test
    fun everyChoiceFitsAPhoneHeldUpright() {
        val (answers, later) = show(width = PHONE_WIDTH)
        for (label in listOf(R.string.conflict_keep_romm, R.string.conflict_keep_device, R.string.conflict_later)) {
            rule.onNode(hasText(text(label)) and hasClickAction()).assertIsDisplayed().assertWidthIsAtLeast(MIN_TARGET)
        }
        rule.onNode(hasText(text(R.string.conflict_later)) and hasClickAction()).performClick()
        rule.runOnIdle {
            assertEquals(emptyList(), answers)
            assertEquals(1, later.size)
        }
    }

    @Test
    fun decideLaterLeavesTheConflict() {
        val (answers, later) = show()
        rule.onNode(hasText(text(R.string.conflict_later)) and hasClickAction()).performClick()
        rule.runOnIdle {
            assertEquals(emptyList(), answers)
            assertEquals(1, later.size)
        }
    }

    @Test
    fun conflictRowOpensTheChoice() {
        val opened = mutableListOf<StatusRow>()
        val row = StatusRow("/g/kirby.iso", DOLPHIN, "Kirby Air Ride", "Dolphin", RowKind.CONFLICT, null, null)
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.NeedsAnswer(1), listOf(row), emptyList(), emptyMap(), false, now, now),
                    StatusActions(onOpen = { opened += it }),
                )
            }
        }
        statusRow(context.getString(R.string.state_conflict)).assertIsDisplayed().performClick()
        rule.runOnIdle { assertEquals(listOf(row), opened) }
    }

    @Test
    fun saveAndStateConflictsOfOneGameBothShow() {
        val save =
            StatusRow(
                "/g/kirby.iso",
                DOLPHIN,
                "Kirby Air Ride",
                "Dolphin",
                RowKind.CONFLICT,
                null,
                null,
                conflict = KIRBY,
            )
        val state = save.copy(slot = 3, conflict = KIRBY.copy(statePath = "StateSaves/GKYE01.s03"))
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(
                        Summary.NeedsAnswer(2),
                        listOf(save, state),
                        emptyList(),
                        emptyMap(),
                        false,
                        now,
                        now,
                    ),
                    StatusActions(),
                )
            }
        }
        statusRow(context.getString(R.string.state_conflict)).assertIsDisplayed()
        statusRow(context.getString(R.string.state_conflict_slot, 3)).assertIsDisplayed()
    }

    private companion object {
        const val DOLPHIN = "org.dolphinemu.dolphinemu"
        val KIRBY = ConflictKey(GameKey(DOLPHIN, "/g/kirby.iso"))
        const val HELD_MS = 2_000L
        val PHONE_WIDTH = 360.dp
        val MIN_TARGET = 48.dp
    }

    @Test
    fun backupsKeptForeverHaveNoLimitInTheNote() {
        val save = Conflict(KIRBY.game.path, 1, DOLPHIN)
        var state by mutableStateOf(
            ConflictUiState(save, "Kirby Air Ride", null, now, now, null, "Dolphin", keepsBackups = true),
        )
        rule.setContent { SaveHallaTheme { ConflictScreen(state, now, {}, {}) } }
        rule.onNodeWithText(text(R.string.conflict_note_forever)).performScrollTo().assertIsDisplayed()
        rule.runOnIdle { state = state.copy(slot = 2) }
        rule.onNodeWithText(text(R.string.conflict_state_note_forever)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theLaunchPopupTellsHowLongTheCopyStays() {
        val game = LaunchGameUi("Kirby Air Ride", now, now, conflict = true)
        var ui by mutableStateOf(LaunchUi(listOf(game)))
        rule.setContent { SaveHallaTheme { LaunchPopupContent(ui, now, {}) } }
        rule.onNodeWithText(text(R.string.launch_conflict_note)).performScrollTo().assertIsDisplayed()
        rule.runOnIdle { ui = LaunchUi(listOf(game), keepsBackups = true) }
        rule.onNodeWithText(text(R.string.launch_conflict_note_forever)).performScrollTo().assertIsDisplayed()
    }
}
