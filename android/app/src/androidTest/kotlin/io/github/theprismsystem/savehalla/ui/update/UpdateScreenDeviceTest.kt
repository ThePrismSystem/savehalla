package io.github.theprismsystem.savehalla.ui.update

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.update.AutoBlock
import io.github.theprismsystem.savehalla.core.update.Release
import io.github.theprismsystem.savehalla.core.update.UpdateProblem
import io.github.theprismsystem.savehalla.core.update.UpdateState
import io.github.theprismsystem.savehalla.core.update.UpdateStep
import io.github.theprismsystem.savehalla.core.update.WhatsNew
import io.github.theprismsystem.savehalla.ui.settings.HelperCardState
import io.github.theprismsystem.savehalla.ui.settings.SettingsActions
import io.github.theprismsystem.savehalla.ui.settings.SettingsScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsUiState
import io.github.theprismsystem.savehalla.ui.settings.UpdateActions
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val NOW = 1_766_400_000_000L

internal fun updateRelease(
    version: String,
    code: Long,
    notes: String = "### Added\n\n- A thing of $version",
) = Release(version, code, "2026-12-31T06:20:41Z", notes, "", "", 6_340_599)

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class UpdateScreenDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val twelve = updateRelease("0.1.0-alpha.12", 100_012)
    private val eleven = updateRelease("0.1.0-alpha.11", 100_011)
    private val waiting = UpdateUi("0.1.0-alpha.10", UpdateState(1, listOf(twelve, eleven)), nowMs = NOW)
    private var updated = 0
    private var later = 0

    private fun text(
        id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    private fun show(
        state: UpdateUi,
        width: Int = 0,
    ) = rule.setContent {
        SaveHallaTheme {
            Box(if (width == 0) Modifier else Modifier.size(width.dp, 600.dp)) {
                UpdateScreen(state, { updated++ }, { later++ })
            }
        }
    }

    @Test
    fun showsTheChangelogOfEachMissedVersionAndBothButtons() {
        show(waiting)
        rule.onNodeWithText(text(R.string.update_title, "0.1.0-alpha.12")).assertIsDisplayed()
        listOf("0.1.0-alpha.12", "0.1.0-alpha.11", "A thing of 0.1.0-alpha.11", "6.3 MB").forEach {
            rule.onNodeWithText(it).assertExists()
        }
        rule.onAllNodesWithText(text(R.string.action_update))[0].performClick()
        rule.onAllNodesWithText(text(R.string.action_later))[0].performClick()
        assertEquals(1 to 1, updated to later)
    }

    @Test
    fun aUpdatesAndBLeavesItForLater() {
        show(waiting)
        rule.onNodeWithTag(UPDATE_TAG).performKeyInput { pressKey(Key.ButtonA) }
        assertEquals(1 to 0, updated to later)
        rule.onNodeWithTag(UPDATE_TAG).performKeyInput { pressKey(Key.ButtonB) }
        assertEquals(1 to 1, updated to later)
    }

    @Test
    fun downScrollsALongChangelog() {
        val notes = (1..80).joinToString("\n") { "- Line $it" }
        show(waiting.copy(state = UpdateState(newer = listOf(twelve.copy(notes = notes)))), width = 320)
        rule.onNodeWithText("Line 80").assertExists()
        val before =
            rule
                .onNodeWithText("Line 1")
                .fetchSemanticsNode()
                .positionInRoot.y
        rule.onNodeWithTag(UPDATE_TAG).performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        val after =
            rule
                .onNodeWithText("Line 1")
                .fetchSemanticsNode()
                .positionInRoot.y
        assertTrue(after < before)
    }

    @Test
    fun onAPhoneTheButtonsStayInSight() {
        val notes = (1..80).joinToString("\n") { "- Line $it" }
        show(waiting.copy(state = UpdateState(newer = listOf(twelve.copy(notes = notes)))), width = 320)
        rule.onAllNodesWithText(text(R.string.action_update))[0].assertIsDisplayed()
        rule.onAllNodesWithText(text(R.string.action_later))[0].assertIsDisplayed()
    }

    @Test
    fun aDownloadTakesThePlaceOfTheButton() {
        show(waiting.copy(step = UpdateStep.Downloading(4_100_000, 6_340_599)))
        rule.onNodeWithText(text(R.string.update_downloading, "0.1.0-alpha.12", "4.1", "6.3")).assertExists()
        rule.onNodeWithTag(UPDATE_TAG).performKeyInput { pressKey(Key.ButtonA) }
        assertEquals(0, updated)
    }

    @Test
    fun tellsWhyAnUpdateDidNotWork() {
        show(waiting.copy(state = waiting.state.copy(problem = UpdateProblem.NOT_OURS)))
        rule.onNodeWithText(text(R.string.update_err_not_ours)).assertExists()
    }

    @Test
    fun saysThatAndroidAsksOnlyWhenItWill() {
        show(waiting.copy(asks = true))
        rule.onNodeWithText(text(R.string.update_checked_asks)).assertExists()
        rule.onNodeWithText(text(R.string.update_checked)).assertDoesNotExist()
    }

    @Test
    fun whatsNewNamesTheHelperAndCloses() {
        val news = WhatsNew("0.1.0-alpha.11", listOf(twelve), NOW)
        var closed = 0
        rule.setContent {
            SaveHallaTheme {
                WhatsNewScreen(UpdateUi("0.1.0-alpha.12", UpdateState(whatsNew = news), helperRunning = false)) {
                    closed++
                }
            }
        }
        rule.onNodeWithText(text(R.string.whats_new_title, "0.1.0-alpha.12")).assertExists()
        rule.onNodeWithText("0.1.0-alpha.11").assertExists()
        rule.onNodeWithText(text(R.string.whats_new_helper_stopped)).assertExists()
        rule.onNodeWithTag(UPDATE_TAG).performKeyInput { pressKey(Key.ButtonA) }
        assertEquals(1, closed)
    }

    @Test
    fun aVersionWaitsUnlessAutomaticUpdatesWillInstallIt() {
        assertTrue(waiting.ready)
        assertFalse(waiting.copy(auto = true).ready)
        assertTrue(waiting.copy(auto = true, block = AutoBlock.RUN_SCRIPT).ready)
        assertTrue(waiting.copy(auto = true, state = waiting.state.copy(asksFor = 100_012)).ready)
        assertFalse(waiting.copy(state = UpdateState()).ready)
    }

    private fun settings(
        update: UpdateUi,
        actions: UpdateActions = UpdateActions(),
    ) {
        val state =
            SettingsUiState(
                Settings(),
                null,
                HelperCardState(true, null, null),
                0,
                null,
                NOW,
                update = update,
            )
        rule.setContent { SaveHallaTheme { SettingsScreen(state, SettingsActions(update = actions)) } }
    }

    private fun scrollTo(text: String) {
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun settingsChecksWhenThereIsNothingNew() {
        var checks = 0
        settings(UpdateUi("0.1.0-alpha.12"), UpdateActions(onCheck = { checks++ }))
        scrollTo(text(R.string.action_check_now))
        rule.onNodeWithText(text(R.string.settings_updates_unchecked, "0.1.0-alpha.12")).assertExists()
        rule.onNodeWithText(text(R.string.action_check_now)).performClick()
        assertEquals(1, checks)
    }

    @Test
    fun settingsOpensTheChangelogOfANewVersion() {
        var opened = 0
        settings(waiting, UpdateActions(onOpen = { opened++ }))
        scrollTo(text(R.string.action_see_whats_new))
        rule
            .onNodeWithText(text(R.string.settings_updates_ready, "0.1.0-alpha.12", "0.1.0-alpha.10"))
            .assertExists()
        rule.onNodeWithText(text(R.string.action_see_whats_new)).performClick()
        assertEquals(1, opened)
    }

    @Test
    fun settingsShowsAProblemAndTheDownload() {
        settings(UpdateUi("1", UpdateState(problem = UpdateProblem.BUSY)))
        scrollTo(text(R.string.update_err_busy))
        rule.onNodeWithText(text(R.string.action_try_again)).assertExists()
    }

    @Test
    fun theSwitchTurnsOnUnlessSomethingElseUpdatesSaveHalla() {
        val turned = mutableListOf<Boolean>()
        settings(UpdateUi("1"), UpdateActions(onAuto = { turned += it }))
        scrollTo(text(R.string.settings_auto_update))
        val row = hasText(text(R.string.settings_auto_update)).and(isToggleable())
        rule.onNode(row).assertIsEnabled().performClick()
        assertEquals(listOf(true), turned)
    }

    @Test
    fun aMissingPermissionLeavesTheSwitchInReach() {
        settings(UpdateUi("1", auto = true, block = AutoBlock.NOT_ALLOWED))
        scrollTo(text(R.string.settings_auto_update))
        rule
            .onNode(hasText(text(R.string.settings_auto_update)).and(isToggleable()))
            .assertIsEnabled()
            .assertIsOn()
        rule.onNodeWithText(text(R.string.settings_auto_update_allow)).assertExists()
    }

    @Test
    fun aHelperStartedByHandTurnsTheSwitchOff() {
        settings(UpdateUi("1", auto = true, block = AutoBlock.RUN_SCRIPT))
        scrollTo(text(R.string.settings_auto_update))
        rule.onNode(hasText(text(R.string.settings_auto_update)).and(isToggleable())).assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.settings_auto_update_by_hand)).assertExists()
    }
}
