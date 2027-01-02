package io.github.theprismsystem.savehalla.ui

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.status.NotBackedUp
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.ui.shell.LEGEND_TAG
import io.github.theprismsystem.savehalla.ui.status.FOCUS_COLUMN_TAG
import io.github.theprismsystem.savehalla.ui.status.NeedsAnswer
import io.github.theprismsystem.savehalla.ui.status.PanelPage
import io.github.theprismsystem.savehalla.ui.status.PanelState
import io.github.theprismsystem.savehalla.ui.status.SUMMARY_TAG
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.status.StatusUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import io.github.theprismsystem.savehalla.ui.versions.VersionsUiState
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
    private val recent = listOf(row("Crazy Taxi", RowKind.UPLOADED), row("Luigi's Mansion", RowKind.UPLOADED))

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
    fun aNewVersionShowsInTheTitle() {
        var opened = 0
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, emptyList(), emptyList(), emptyMap(), false, now, now),
                    StatusActions(),
                    onUpdate = { opened++ },
                )
            }
        }
        val button = rule.onNodeWithText(text(R.string.action_update_ready))
        val bounds = button.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val screen = rule.onRoot().fetchSemanticsNode().size
        assertTrue(bounds.left >= 0 && bounds.right <= screen.width, "$bounds in $screen")
        button.performClick()
        assertEquals(1, opened)
    }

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
    fun aHelperThatDidNotStartSaysWhy() {
        var files = 0
        val actions = StatusActions(onStartFile = { files++ })
        var state by mutableStateOf(
            StatusUiState(
                Summary.HelperStopped,
                needs,
                recent,
                emptyMap(),
                false,
                now,
                now,
                helperProblem = LaunchResult.Denied,
            ),
        )
        rule.setContent { SaveHallaTheme { StatusScreen(state, actions) } }
        rule.onNodeWithText(text(R.string.helper_denied)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.starter_script)).performClick()
        rule.runOnIdle { assertEquals(1, files) }
        rule.onNodeWithText(text(R.string.action_start_helper)).assertIsDisplayed()
        state = state.copy(summary = Summary.AllInRomm)
        rule.onNodeWithText(text(R.string.helper_denied)).assertDoesNotExist()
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
        gameRow("Crazy Taxi").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        gameRow("Luigi's Mansion").assertIsFocused()
    }

    private fun inLegend(id: Int) =
        rule.onNode(hasText(" ${text(id)}", substring = true) and hasAnyAncestor(hasTestTag(LEGEND_TAG)))

    @Test
    fun withoutQuestionsXIsNotOffered() {
        shows(recent)
        inLegend(R.string.action_details).assertIsDisplayed()
        inLegend(R.string.legend_answer_next).assertDoesNotExist()
    }

    @Test
    fun legendSaysWhatTheButtonsDo() {
        show()
        rule.onNodeWithText("A ${text(R.string.action_answer)}").assertIsDisplayed()
        inLegend(R.string.legend_answer_next).assertIsDisplayed()
        gameRow("Crazy Taxi").performClick()
        listOf(
            R.string.action_older_saves,
            R.string.action_details,
            R.string.legend_answer_next,
            R.string.action_upload_now,
        ).forEach { inLegend(it).assertIsDisplayed() }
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
        header("").assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        gameRow("Crazy Taxi").assertIsFocused()
        games = listOf(row("Astro Boy", RowKind.UPLOADED)) + recent
        gameRow("Astro Boy").assertIsDisplayed()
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
        list.performScrollToIndex(20)
        rule.waitForIdle()
        gameRow("Game 20").assertIsDisplayed()
        asked = needs
        gameRow("Pokemon XG").assertIsDisplayed()
    }

    @Test
    fun xOpensTheNextQuestionWithoutAFocusedRow() {
        var answered = 0
        rule.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, needs, emptyList(), emptyMap(), false, now, now),
                    StatusActions(onAnswerNext = { answered++ }),
                )
            }
        }
        // Its list is empty, so no row can have the focus.
        filter(R.string.filter_not_backed_up)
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

    private fun shows(
        games: List<StatusRow>,
        asks: List<StatusRow> = emptyList(),
        rommRead: Boolean = true,
        actions: StatusActions = StatusActions(),
    ) = rule.setContent {
        SaveHallaTheme {
            StatusScreen(
                StatusUiState(Summary.AllInRomm, asks, games, emptyMap(), false, now, now, rommRead = rommRead),
                actions,
            )
        }
    }

    /** The line of a console, not the details of a game on it. */
    private fun header(console: String) =
        rule.onNode(hasText(console.ifEmpty { text(R.string.group_other) }) and IS_HEADER)

    /** On a small screen, the lower ones aren't there until the list scrolls to them. */
    private fun toHeader(console: String) =
        header(console).also {
            list.performScrollToNode(
                hasText(console) and IS_HEADER,
            )
        }

    private fun toRow(title: String) =
        gameRow(title).also {
            list.performScrollToNode(hasText(title) and SemanticsMatcher.keyIsDefined(NeedsAnswer))
        }

    private fun count(
        id: Int,
        count: Int,
    ) = InstrumentationRegistry
        .getInstrumentation()
        .targetContext.resources
        .getQuantityString(id, count, count)

    private fun filter(id: Int) =
        rule.onNode(hasText(text(id)) and isSelectable()).performSemanticsAction(SemanticsActions.OnClick)

    private fun press(key: Key) = rule.onRoot().performKeyInput { pressKey(key) }

    private val library =
        listOf(
            row("Celeste", "Nintendo Switch", RowKind.WAITING),
            row("Daxter", "PSP"),
            row("Fable", "Xbox"),
            row("Hades", "Nintendo Switch"),
            row("Persona", "PS Vita", RowKind.LEFT_OUT).copy(reason = NotBackedUp.SHARED_FOLDER),
        )

    @Test
    fun consolesAreClosedAndSayHowTheirSavesStand() {
        shows(library)
        header("Xbox").assertIsFocused().assert(hasText(text(R.string.group_in_romm)))
        header("Nintendo Switch").assert(hasText(count(R.plurals.group_under_way, 1)))
        gameRow("Hades").assertDoesNotExist()
        toHeader("PS Vita").assert(hasText(count(R.plurals.group_not_backed_up, 1)))
        toHeader("Nintendo Switch")
        header("Nintendo Switch").performClick()
        gameRow("Hades").assertIsDisplayed()
        gameRow("Fable").assertDoesNotExist()
        header("Nintendo Switch").performClick()
        gameRow("Hades").assertDoesNotExist()
    }

    @Test
    fun failedSavesAreAboveTheConsoles() {
        shows(library + row("Ico", "PlayStation 2", RowKind.FAILED))
        gameRow("Ico").assertIsFocused().assert(hasText(text(R.string.state_failed)))
        gameRow("Hades").assertDoesNotExist()
    }

    @Test
    fun theGamepadOpensAConsoleAndGoesToTheNext() {
        val opened = mutableListOf<String>()
        shows(library, actions = StatusActions(onOpen = { opened += it.title }))
        header("Xbox").assertIsFocused()
        press(Key.ButtonA)
        press(Key.DirectionDown)
        gameRow("Fable").assertIsFocused()
        press(Key.ButtonA)
        assertEquals(listOf("Fable"), opened)
        press(Key.DirectionDown)
        header("Nintendo Switch").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        gameRow("Celeste").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun aHeadingNamesWhatADoes() {
        shows(library)
        header("Xbox").assertIsFocused()
        inLegend(R.string.legend_open).assertIsDisplayed()
        inLegend(R.string.action_older_saves).assertDoesNotExist()
        press(Key.ButtonA)
        inLegend(R.string.legend_close).assertIsDisplayed()
        press(Key.DirectionDown)
        gameRow("Fable").assertIsFocused()
        inLegend(R.string.action_older_saves).assertIsDisplayed()
        inLegend(R.string.legend_close).assertDoesNotExist()
        // A touched one has the focus too.
        header("Xbox").performClick().assertIsFocused()
        inLegend(R.string.legend_open).assertIsDisplayed()
    }

    @Test
    fun theProblemsNameWhatADoes() {
        show(Summary.Noted(2), failures = many.take(2))
        rule.onNodeWithText(problems(2)).performClick().assertIsFocused()
        inLegend(R.string.legend_close).assertIsDisplayed()
        press(Key.DirectionDown)
        rule.onNodeWithText(many[0]).assertIsFocused()
        inLegend(R.string.legend_close).assertDoesNotExist()
        rule.onNodeWithText("A ${text(R.string.action_answer)}").assertDoesNotExist()
    }

    /** Far more games than fit, so the next console isn't on the screen and its line stays over its games. */
    @Test
    fun aLongConsoleKeepsItsLineInView() {
        val many = List(200) { row("Game %03d".format(it), "GameCube") }
        shows(many + row("Daxter", "PSP"))
        press(Key.ButtonA)
        repeat(20) { press(Key.DirectionDown) }
        gameRow("Game 019").assertIsFocused().assertIsDisplayed()
        header("GameCube").assertIsDisplayed()
        repeat(15) { press(Key.DirectionUp) }
        gameRow("Game 004").assertIsFocused()
        val line = header("GameCube").getUnclippedBoundsInRoot()
        assertTrue(gameRow("Game 004").getUnclippedBoundsInRoot().top >= line.bottom - 1.dp)
    }

    @Test
    fun aSearchFindsGamesOfClosedConsoles() {
        shows(library, needs)
        rule.onNodeWithContentDescription(text(R.string.status_search)).performTextInput("ha")
        gameRow("Hades").assertIsDisplayed()
        gameRow("Pokemon XG").assertDoesNotExist()
        rule.onNodeWithContentDescription(text(R.string.status_search)).performTextInput("lo")
        val text =
            InstrumentationRegistry.getInstrumentation().targetContext.getString(
                R.string.games_empty_search,
                "halo",
            )
        rule.onNodeWithText(text).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_add_folder)).assertDoesNotExist()
    }

    @Test
    fun theFiltersShowTheirGames() {
        shows(library, needs)
        filter(R.string.filter_not_backed_up)
        toRow("Persona").assertIsDisplayed().assert(hasText(text(R.string.reason_shared_folder)))
        gameRow("Pokemon XG").assertDoesNotExist()
        filter(R.string.filter_recent)
        toRow("Hades").assertIsDisplayed()
        gameRow("Persona").assertDoesNotExist()
        filter(R.string.status_needs_header)
        gameRow("Pokemon XG").assertIsDisplayed()
        gameRow("Hades").assertDoesNotExist()
    }

    @Test
    fun aGameThatIsntBackedUpSaysWhyInItsDetails() {
        val reasons =
            mapOf(
                NotBackedUp.NO_ID to R.string.games_no_id,
                NotBackedUp.HISTORY_UNREADABLE to R.string.games_history_unreadable,
                NotBackedUp.NO_CORE_INFO to R.string.games_no_core_info,
                NotBackedUp.SHARED_FOLDER to R.string.games_shared_folder,
                NotBackedUp.NO_CORE to R.string.games_no_core,
                NotBackedUp.NO_CORE_FOLDER to R.string.games_no_core_folder,
                NotBackedUp.NEWER_IN_APP to R.string.games_newer_in_app,
                NotBackedUp.OTHER_FORMAT to R.string.games_other_format,
                NotBackedUp.CARD_SAVE to R.string.games_card_save,
                NotBackedUp.NOT_IN_ROMM to R.string.game_not_in_romm_detail,
            )
        shows(reasons.keys.map { row(it.name, RowKind.LEFT_OUT).copy(reason = it) })
        reasons.forEach { (reason, text) ->
            // A tap could miss a row that the edge of the screen cuts off.
            toRow(reason.name).performSemanticsAction(SemanticsActions.OnClick)
            rule.onNodeWithText(text(text)).assertExists()
            rule.onNodeWithText(text(R.string.slot_none)).assertDoesNotExist()
        }
    }

    @Test
    fun theDetailsSayHowTheGameWasFoundAndWhoSharesItsSave() {
        val found =
            mapOf(
                MatchedBy.HASH to text(R.string.found_by_file),
                MatchedBy.ID to text(R.string.found_by_id).format("0100"),
                MatchedBy.TITLE to text(R.string.found_by_title),
                MatchedBy.ANSWER to text(R.string.found_by_answer),
            )
        val rows =
            found.keys.map {
                row(it.name, RowKind.UPLOADED)
                    .copy(matchedBy = it, titleId = "0100", emulator = "Asterwake + Peanuts", sharesSave = true)
            }
        val panel = PanelState()
        shows(rows, actions = StatusActions(panel = panel))
        found.forEach { (by, text) ->
            toRow(by.name).performSemanticsAction(SemanticsActions.OnClick)
            rule.runOnIdle { panel.show(rows.single { it.title == by.name }, PanelPage.DETAILS) }
            rule.onNodeWithText(text).assertExists()
            rule.runOnIdle(panel::close)
        }
        rule.runOnIdle { panel.show(rows.last(), PanelPage.DETAILS) }
        rule.onNodeWithText(text(R.string.games_same_save).format("Asterwake and Peanuts")).assertExists()
    }

    /** On a small screen the buttons are below what fits, and on a large one nothing scrolls. */
    private fun tapOlder() {
        val older = hasText(text(R.string.action_older_saves)) and hasClickAction()
        val scrolls = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        if (rule.onAllNodes(older and hasAnyAncestor(scrolls)).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNode(older).performScrollTo()
        }
        rule.onNode(older).performClick()
    }

    @Test
    fun olderSavesOpenFromTheDetailsAndTheRow() {
        val opened = mutableListOf<Pair<String?, String>>()
        val rows =
            listOf(
                "org.dolphin",
                "org.ishiiruka",
            ).map { row("Kirby", RowKind.UPLOADED).copy(pkg = it, emulator = it) }
        val open = { row: StatusRow -> opened += row.pkg to row.title }
        shows(rows, actions = StatusActions(onOpen = open, onOlderSaves = open))
        val second = rule.onNode(hasText("org.ishiiruka") and SemanticsMatcher.keyIsDefined(NeedsAnswer))
        list.performScrollToNode(hasText("org.ishiiruka"))
        second.performClick()
        tapOlder()
        list.performScrollToNode(hasText("org.ishiiruka"))
        second.performClick()
        assertEquals(List(2) { "org.ishiiruka" to "Kirby" }, opened.toList())
    }

    @Test
    fun aGameWithTwoDifferentSavesStillHasItsOlderOnes() {
        var older = 0
        val asks = listOf(row("Kirby", RowKind.CONFLICT))
        shows(emptyList(), asks, actions = StatusActions(onOlderSaves = { older++ }))
        tapOlder()
        rule.runOnIdle { assertEquals(1, older) }
    }

    @Test
    fun noGameIsSaidToBeMissingBeforeRommsGamesAreRead() {
        shows(emptyList(), rommRead = false)
        rule.onNodeWithText(text(R.string.games_romm_not_read)).assertIsDisplayed()
    }

    @Test
    fun withoutGamesTheScreenOffersToAddAFolder() {
        var adds = 0
        shows(emptyList(), actions = StatusActions(onAddFolder = { adds++ }))
        rule.onNodeWithText(text(R.string.games_empty)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_add_folder)).performClick()
        rule.runOnIdle { assertEquals(1, adds) }
    }

    @Test
    fun aConsoleCountsTheSaveThatNeedsAnAnswer() {
        shows(listOf(row("Celeste", "Nintendo Switch")), listOf(row("Hades", "Nintendo Switch", RowKind.CONFLICT)))
        header("Nintendo Switch").assert(hasText(count(R.plurals.group_asking, 1)))
        header(
            "Nintendo Switch",
        ).assert(hasText(count(R.plurals.group_games, 2)))
    }

    @Test
    fun whatIsOpenSurvivesARecreatedScreen() {
        val restorer = StateRestorationTester(rule)
        restorer.setContent {
            SaveHallaTheme {
                StatusScreen(
                    StatusUiState(Summary.AllInRomm, emptyList(), library, emptyMap(), false, now, now),
                    StatusActions(),
                )
            }
        }
        header("Nintendo Switch").performClick()
        gameRow("Hades").performClick()
        restorer.emulateSavedInstanceStateRestore()
        // The game chosen before has the focus again.
        gameRow("Hades").assertIsFocused()
        gameRow("Fable").assertDoesNotExist()
    }

    @Test
    fun anOpenPageHasRoomOnTheSmallestScreen() {
        val panel = PanelState()
        rule.setContent {
            SaveHallaTheme {
                // What the app's frame leaves of a screen of 320 x 640 dp.
                Box(Modifier.requiredSize(188.dp, 594.dp)) {
                    StatusScreen(
                        StatusUiState(Summary.AllInRomm, emptyList(), library, emptyMap(), false, now, now),
                        StatusActions(panel = panel),
                        onUpdate = {},
                    )
                }
            }
        }
        rule.onNodeWithText(text(R.string.action_update_ready)).assertIsDisplayed()
        header("Xbox").performClick()
        gameRow("Fable").performClick()
        rule.runOnIdle {
            panel.show(library.first { it.title == "Fable" }, PanelPage.OLDER)
            panel.older = VersionsUiState("Fable", emptyList())
        }
        val page = rule.onNodeWithTag(FOCUS_COLUMN_TAG).getUnclippedBoundsInRoot()
        assertTrue(page.bottom - page.top > 160.dp, "the page has ${page.bottom - page.top}")
    }

    private companion object {
        val IS_HEADER =
            SemanticsMatcher.keyIsDefined(SemanticsActions.Expand) or
                SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse)
    }
}
