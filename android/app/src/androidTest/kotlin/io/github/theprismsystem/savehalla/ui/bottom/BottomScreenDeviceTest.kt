package io.github.theprismsystem.savehalla.ui.bottom

import android.hardware.display.DisplayManager
import android.os.ParcelFileDescriptor
import android.view.Display
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.share.ShareTarget
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.ui.share.UseRow
import io.github.theprismsystem.savehalla.ui.share.UseUiState
import io.github.theprismsystem.savehalla.ui.status.FOCUS_COLUMN_TAG
import io.github.theprismsystem.savehalla.ui.status.FocusUi
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.status.StatusUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/** An overlay display stands in for the Thor's bottom screen. Android lists it for presentations too. */
@RunWith(AndroidJUnit4::class)
class BottomScreenDeviceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val now = 1_766_400_000_000L
    private val row =
        StatusRow(
            "/g/Luigi's Mansion.iso",
            "org.dolphinemu.dolphinemu",
            "Luigi's Mansion",
            "Dolphin",
            RowKind.UPLOADED,
            now - 60_000,
            null,
        )
    private val state = StatusUiState(Summary.AllInRomm, emptyList(), listOf(row), emptyMap(), true, now, now)
    private val focused = MutableStateFlow<FocusUi?>(FocusUi(row, state))

    private val actions = StatusActions()

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use {
            it.readBytes()
        }
    }

    private fun presentationDisplays(): Array<Display> =
        instrumentation.targetContext
            .getSystemService(DisplayManager::class.java)
            .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)

    private fun addDisplay() {
        shell("settings put global overlay_display_devices 1080x1240/320")
        rule.waitUntil(WAIT_MS) { presentationDisplays().isNotEmpty() }
    }

    private fun removeDisplay() {
        shell("settings delete global overlay_display_devices")
        rule.waitUntil(WAIT_MS) { presentationDisplays().isEmpty() }
    }

    @After
    fun cleanUp() = removeDisplay()

    private fun show(): BottomScreenController {
        lateinit var controller: BottomScreenController
        rule.runOnUiThread { controller = BottomScreenController(rule.activity, focused, actions) }
        rule.setContent {
            val elsewhere by controller.showing.collectAsState()
            SaveHallaTheme { StatusScreen(state, actions, panelElsewhere = elsewhere) }
        }
        return controller
    }

    @Test
    fun focusedGameShowsOnTheSecondDisplay() {
        addDisplay()
        val controller = show()
        rule.waitUntil(WAIT_MS) { controller.showing.value }
        rule.onNode(hasTestTag(BOTTOM_SCREEN_TAG)).assertIsDisplayed()
        rule.onNode(hasText(row.title) and hasAnyAncestorTagged(BOTTOM_SCREEN_TAG)).assertIsDisplayed()
        assertNotEquals(Display.DEFAULT_DISPLAY, controller.displayId)
    }

    @Test
    fun statusDropsItsColumnWhileTheSecondDisplayShowsIt() {
        addDisplay()
        val controller = show()
        rule.waitUntil(WAIT_MS) { controller.showing.value }
        rule.onNodeWithTag(FOCUS_COLUMN_TAG).assertDoesNotExist()
    }

    /** The gamepad stays with the main screen, which has the focus, and drives the panel on the other. */
    @Test
    fun theDetailsOpenOnTheSecondDisplay() {
        addDisplay()
        val controller = show()
        rule.waitUntil(WAIT_MS) { controller.showing.value }
        val context = instrumentation.targetContext
        val details = hasText(context.getString(R.string.action_details)) and hasClickAction()
        rule.onNode(details).performClick()
        val file = hasText(context.getString(R.string.details_file)) and hasAnyAncestorTagged(BOTTOM_SCREEN_TAG)
        rule.onNode(file).assertIsDisplayed()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BUTTON_B)
        rule.waitForIdle()
        rule.onNode(details).assertIsDisplayed()
    }

    /** The list starts with the focus on the line of its only console, which is open. */
    @Test
    fun theButtonsOfTheConsolesLineShowOnTheSecondDisplay() {
        addDisplay()
        val controller = show()
        rule.waitUntil(WAIT_MS) { controller.showing.value }
        val legend = { id: Int ->
            val name = instrumentation.targetContext.getString(id)
            rule.onNode(hasText("A $name") and hasAnyAncestorTagged(BOTTOM_SCREEN_TAG))
        }
        legend(R.string.legend_close).assertIsDisplayed()
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitForIdle()
        legend(R.string.legend_open).assertIsDisplayed()
    }

    @Test
    fun removingTheDisplayBringsTheColumnBack() {
        addDisplay()
        val controller = show()
        rule.waitUntil(WAIT_MS) { controller.showing.value }
        removeDisplay()
        rule.waitUntil(WAIT_MS) { !controller.showing.value }
        rule.onNodeWithTag(FOCUS_COLUMN_TAG).assertExists()
        rule.onNodeWithTag(BOTTOM_SCREEN_TAG).assertDoesNotExist()
    }

    @Test
    fun oneScreenKeepsTheColumn() {
        val controller = show()
        rule.onNodeWithTag(FOCUS_COLUMN_TAG).assertExists()
        assertFalse(controller.showing.value)
    }

    private fun hasAnyAncestorTagged(tag: String) =
        androidx.compose.ui.test
            .hasAnyAncestor(hasTestTag(tag))

    private companion object {
        const val WAIT_MS = 10_000L
    }

    @Test
    fun theOtherEmulatorsShowOnTheSecondDisplay() {
        val usable = row.copy(usable = true)
        focused.value = FocusUi(usable, state.copy(games = listOf(usable)))
        addDisplay()
        val controller = show()
        rule.waitUntil(WAIT_MS) { controller.showing.value }
        val context = instrumentation.targetContext
        rule.onNode(hasText(context.getString(R.string.action_use)) and hasClickAction()).performClick()
        rule.runOnIdle {
            actions.panel.use.state =
                UseUiState("Dolphin", now, listOf(UseRow("org.other", "Other", ShareTarget.Has.NO_SAVE)))
        }
        rule.onNode(hasText("Other") and hasAnyAncestorTagged(BOTTOM_SCREEN_TAG)).assertIsDisplayed()
    }
}
