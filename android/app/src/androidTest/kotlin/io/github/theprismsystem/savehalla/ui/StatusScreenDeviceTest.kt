package io.github.theprismsystem.savehalla.ui

import android.view.KeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.ui.shell.LEGEND_TAG
import io.github.theprismsystem.savehalla.ui.status.NeedsAnswer
import io.github.theprismsystem.savehalla.ui.status.SUMMARY_TAG
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.status.StatusUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class StatusScreenDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val now = 1_766_400_000_000L

    private fun row(
        title: String,
        kind: RowKind,
    ) = StatusRow(
        "/g/$title.iso",
        "org.dolphinemu.dolphinemu",
        title,
        "Dolphin",
        kind,
        now - 60_000,
        null,
        if (kind == RowKind.WHICH_GAME) 2 else 0,
    )

    private fun row(
        title: String,
        console: String,
        kind: RowKind = RowKind.UPLOADED,
    ) = row(title, kind).copy(console = console)

    private val needs = listOf(row("Pokemon XG", RowKind.WHICH_GAME))
    private val recent = listOf(row("Luigi's Mansion", RowKind.UPLOADED), row("Crazy Taxi", RowKind.UPLOADED))

    private fun show(
        summary: Summary = Summary.AllInRomm,
        fontScale: Float = 1f,
        failures: List<String> = emptyList(),
        notificationsOff: Boolean = false,
        actions: StatusActions = StatusActions(),
    ) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                SaveHallaTheme {
                    StatusScreen(
                        StatusUiState(
                            summary,
                            needs,
                            recent,
                            emptyMap(),
                            false,
                            now,
                            now,
                            failures = failures,
                            notificationsOff = notificationsOff,
                        ),
                        actions,
                    )
                }
            }
        }
    }

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    /** A game row, not the focus panel's title for the same game. */
    private fun gameRow(title: String) = rule.onNode(hasText(title) and SemanticsMatcher.keyIsDefined(NeedsAnswer))

    @Test
    fun showsSummarySentence() {
        show()
        rule.onNodeWithTag(SUMMARY_TAG).assertTextEquals(text(R.string.status_all_in_romm))
    }

    @Test
    fun gamesLeftOutAreInTheHeadline() {
        show(Summary.LeftOut(2))
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        rule.onNodeWithTag(SUMMARY_TAG).assertTextEquals(resources.getQuantityString(R.plurals.status_left_out, 2, 2))
    }

    @Test
    fun emulatorFailureShowsUnderTheHeadline() {
        show(Summary.Failing(1), failures = listOf("Dolphin: Can't find Dolphin's saves"))
        rule.onNodeWithText("Dolphin: Can't find Dolphin's saves").assertIsDisplayed()
    }

    @Test
    fun notificationsOffSaysSoAndOffersTheSetting() {
        val opened = mutableListOf<Unit>()
        show(notificationsOff = true, actions = StatusActions(onAllowNotifications = { opened += Unit }))
        rule.onNodeWithText(text(R.string.status_notifications_off)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_allow_notifications)).performClick()
        assertEquals(1, opened.size)
    }

    @Test
    fun notificationsOnSaysNothingAboutThem() {
        show()
        rule.onNodeWithText(text(R.string.status_notifications_off)).assertDoesNotExist()
    }

    @Test
    fun needsAnswerRowUsesAmber() {
        show()
        gameRow("Pokemon XG").assert(SemanticsMatcher.expectValue(NeedsAnswer, true))
        gameRow("Crazy Taxi").assert(SemanticsMatcher.expectValue(NeedsAnswer, false))
    }

    @Test
    fun dpadMovesFocusDownTheList() {
        show()
        gameRow("Pokemon XG").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        rule
            .onNodeWithText(
                text(R.string.group_other),
            ).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionDown) }
        gameRow("Luigi's Mansion").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        gameRow("Crazy Taxi").assertIsFocused()
    }

    @Test
    fun legendShowsThreeButtons() {
        show()
        listOf(R.string.legend_open, R.string.legend_answer_next, R.string.legend_upload_now).forEach {
            rule
                .onNode(
                    hasText(text(it), substring = true) and hasAnyAncestor(hasTestTag(LEGEND_TAG)),
                ).assertIsDisplayed()
        }
    }

    @Test
    fun fontScale2xKeepsSummaryVisible() {
        // The longest summary, so it has to wrap at twice the font size.
        show(Summary.HelperStopped, fontScale = 2f)
        val layouts = mutableListOf<TextLayoutResult>()
        rule
            .onNodeWithTag(SUMMARY_TAG)
            .assertIsDisplayed()
            .assertTextEquals(text(R.string.status_helper_stopped))
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue(layout.lineCount > 1)
        assertFalse(layout.didOverflowHeight)
    }

    @Test
    fun aNewFirstRowDoesNotTakeTheFocus() {
        var games by mutableStateOf(recent)
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, emptyList(), games, emptyMap(), false, now, now),
                    StatusActions(),
                )
            }
        }
        gameRow("Luigi's Mansion").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        gameRow("Crazy Taxi").assertIsFocused()
        games = listOf(row("Pikmin", RowKind.UPLOADED)) + recent
        gameRow("Pikmin").assertIsDisplayed()
        gameRow("Crazy Taxi").assertIsFocused()
    }

    @Test
    fun theFirstQuestionComesIntoView() {
        val many = List(30) { row("Game $it", RowKind.UPLOADED) }
        var asked by mutableStateOf(emptyList<StatusRow>())
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, asked, many, emptyMap(), false, now, now),
                    StatusActions(),
                )
            }
        }
        rule.onNode(hasScrollAction()).performScrollToIndex(20)
        rule.waitForIdle()
        asked = needs
        gameRow("Pokemon XG").assertIsDisplayed()
    }

    @Test
    fun xOpensTheNextQuestionWithoutAFocusedRow() {
        var answered = 0
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, emptyList(), emptyList(), emptyMap(), false, now, now),
                    StatusActions(onAnswerNext = { answered++ }),
                )
            }
        }
        rule.waitForIdle()
        // As the system sends it: only a key from the window's own queue counts as unhandled.
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BUTTON_X)
        rule.runOnIdle { assertEquals(1, answered) }
    }

    private fun problems(count: Int) =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext.resources
            .getQuantityString(R.plurals.status_problems, count, count)

    private val list get() = rule.onNode(hasScrollToNodeAction())

    /** So many that they don't fit on the screen. */
    private val many =
        List(12) { "Emulator $it: ${"its save folder is used for other games or files too. ".repeat(4)}" }

    @Test
    fun severalProblemsStartClosedAndScrollWithTheGames() {
        show(Summary.Noted(many.size), failures = many)
        rule.onNodeWithText(many[0]).assertDoesNotExist()
        gameRow("Pokemon XG").assertIsDisplayed()
        rule.onNodeWithText(problems(many.size)).performClick()
        rule.onNodeWithText(many[0]).assertIsDisplayed()
        list.performScrollToNode(hasText(many.last()))
        rule.onNodeWithText(many.last()).assertIsDisplayed()
        list.performScrollToNode(hasText("Crazy Taxi") and SemanticsMatcher.keyIsDefined(NeedsAnswer))
        gameRow("Crazy Taxi").assertIsDisplayed()
        list.performScrollToNode(hasText(problems(many.size)))
        rule.onNodeWithText(problems(many.size)).performClick()
        rule.onNodeWithText(many[0]).assertDoesNotExist()
    }

    @Test
    fun theGamepadOpensAndClosesTheProblems() {
        val opened = mutableListOf<StatusRow>()
        show(Summary.Noted(2), failures = many.take(2), actions = StatusActions(onOpen = { opened += it }))
        gameRow("Pokemon XG").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.onNodeWithText(problems(2)).assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.ButtonA) }
        rule.onNodeWithText(many[0]).assertIsDisplayed()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText(many[0]).assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.onRoot().performKeyInput { pressKey(Key.ButtonA) }
        rule.onNodeWithText(many[0]).assertDoesNotExist()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun theProblemsHeaderAnswersAfterTheProblemsChanged() {
        var failures by mutableStateOf(many.take(2))
        val opened = mutableListOf<StatusRow>()
        rule.setContent {
            SaveHallaTheme {
                val now =
                    StatusUiState(Summary.Noted(2), needs, recent, emptyMap(), false, now, now, failures = failures)
                StatusScreen(now, StatusActions(onOpen = { opened += it }))
            }
        }
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.onNodeWithText(problems(2)).assertIsFocused()
        rule.runOnIdle { failures = many.take(3) }
        rule.onNodeWithText(problems(3)).assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.ButtonA) }
        rule.onNodeWithText(many[0]).assertIsDisplayed()
        // With the focus on a game again, A opens that game.
        rule.onRoot().performKeyInput { pressKey(Key.ButtonA) }
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        gameRow("Pokemon XG").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.ButtonA) }
        assertEquals(listOf("Pokemon XG"), opened.map { it.title })
    }

    private fun shows(recent: List<StatusRow>) =
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, emptyList(), recent, emptyMap(), false, now, now),
                    StatusActions(),
                )
            }
        }

    private fun saves(count: Int) =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext.resources
            .getQuantityString(R.plurals.group_saves, count, count)

    @Test
    fun aClosedConsoleSaysHowItsSavesStand() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        shows(
            listOf(
                row("Rhythm Heaven", "Nintendo DS"),
                row("Hades", "Nintendo Switch"),
                row("Celeste", "Nintendo Switch", RowKind.WAITING),
                row("Persona", "PS Vita", RowKind.NOT_IN_ROMM),
                row("Daxter", "PSP"),
            ),
        )
        gameRow("Rhythm Heaven").assertIsFocused()
        gameRow("Hades").assertDoesNotExist()
        rule
            .onNodeWithText(
                context.resources.getQuantityString(R.plurals.group_under_way, 1, saves(2), 1),
            ).assertIsDisplayed()
        rule
            .onNodeWithText(
                context.resources.getQuantityString(R.plurals.group_not_in_romm, 1, saves(1), 1),
            ).assertIsDisplayed()
        list.performScrollToNode(hasText("PSP"))
        list.performScrollToNode(hasText("Nintendo Switch"))
        rule.onNodeWithText("Nintendo Switch").performClick()
        gameRow("Hades").assertIsDisplayed()
        rule.onNodeWithText("Nintendo Switch").performClick()
        gameRow("Hades").assertDoesNotExist()
    }

    @Test
    fun aConsoleWithAFailedSaveIsFirstAndOpen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        shows(listOf(row("Hades", "Nintendo Switch"), row("Ico", "PlayStation 2", RowKind.FAILED)))
        gameRow("Ico").assertIsFocused()
        rule
            .onNodeWithText(
                context.resources.getQuantityString(R.plurals.group_failed, 1, saves(1), 1),
            ).assertIsDisplayed()
        gameRow("Hades").assertDoesNotExist()
    }

    @Test
    fun theGamepadOpensAndClosesAConsole() {
        shows(listOf(row("Rhythm Heaven", "Nintendo DS"), row("Hades", "Nintendo Switch")))
        gameRow("Rhythm Heaven").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.onNodeWithText("Nintendo Switch").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.ButtonA) }
        gameRow("Hades").assertIsDisplayed()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        gameRow("Hades").assertDoesNotExist()
    }

    @Test
    fun aConsoleStaysOpenWhenAnotherSyncsAfterIt() {
        var games by mutableStateOf(listOf(row("Rhythm Heaven", "Nintendo DS")))
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, emptyList(), games, emptyMap(), false, now, now),
                    StatusActions(),
                )
            }
        }
        gameRow("Rhythm Heaven").assertIsDisplayed()
        rule.runOnIdle { games = listOf(row("Hades", "Nintendo Switch")) + games }
        gameRow("Hades").assertIsDisplayed()
        gameRow("Rhythm Heaven").assertIsDisplayed()
    }

    @Test
    fun aConsoleCountsTheSaveThatNeedsAnAnswer() {
        rule.setContent {
            SaveHallaTheme {
                val asked = listOf(row("Hades", "Nintendo Switch", RowKind.CONFLICT))
                val synced = listOf(row("Celeste", "Nintendo Switch"))
                StatusScreen(
                    StatusUiState(Summary.NeedsAnswer(1), asked, synced, emptyMap(), false, now, now),
                    StatusActions(),
                )
            }
        }
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        rule.onNodeWithText(resources.getQuantityString(R.plurals.group_asking, 1, saves(2), 1)).assertIsDisplayed()
    }

    @Test
    fun openConsolesSurviveARecreatedScreen() {
        val restorer = StateRestorationTester(rule)
        val games = listOf(row("Rhythm Heaven", "Nintendo DS"), row("Hades", "Nintendo Switch"))
        restorer.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, emptyList(), games, emptyMap(), false, now, now),
                    StatusActions(),
                )
            }
        }
        rule.onNodeWithText("Nintendo Switch").performClick()
        rule.onNodeWithText("Nintendo DS").performClick()
        restorer.emulateSavedInstanceStateRestore()
        gameRow("Hades").assertIsDisplayed()
        gameRow("Rhythm Heaven").assertDoesNotExist()
    }
}
