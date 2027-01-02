package io.github.theprismsystem.savehalla.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.emulators.EmulatorRow
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsScreen
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsUiState
import io.github.theprismsystem.savehalla.ui.share.DifferentSaves
import io.github.theprismsystem.savehalla.ui.share.SaveToChoose
import io.github.theprismsystem.savehalla.ui.share.WhichSavesScreen
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** The question about games with different saves, and the switch that can lead to it. */
@RunWith(AndroidJUnit4::class)
class WhichSavesScreenDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = 1_766_400_000_000L
    private val answers = mutableListOf<Map<String, String?>>()
    private var later = 0

    private fun save(
        name: String,
        daysAgo: Int,
    ) = SaveToChoose("org.$name", name, "1", now - daysAgo * 86_400_000L)

    private val games =
        listOf(
            DifferentSaves("/g/ff7", "Final Fantasy VII", listOf(save("DuckStation", 0), save("RetroArch", 9))),
            DifferentSaves("/g/hk", "Hollow Knight", listOf(save("Eden Duo", 1), save("Peanuts Native", 3))),
        )

    private fun show() =
        rule.setContent {
            SaveHallaTheme { WhichSavesScreen(games, now, { answers += it }, { later++ }) }
        }

    private fun choice(name: String) = rule.onNode(hasText(name) and hasClickAction())

    @Test
    fun theLastPlayedIsChosenUntilThePlayerPicksAnother() {
        show()
        choice("DuckStation").assertIsSelected()
        choice("RetroArch").assertIsNotSelected().performClick()
        choice("RetroArch").assertIsSelected()
        choice("DuckStation").assertIsNotSelected()
        rule.onNode(hasText(context.getString(R.string.saves_use)) and hasClickAction()).performClick()
        assertEquals(listOf(mapOf<String, String?>("/g/ff7" to "org.RetroArch", "/g/hk" to "org.Eden Duo")), answers)
    }

    @Test
    fun aGameCanKeepItsDifferentSaves() {
        show()
        val separate = rule.onAllNodes(hasText(context.getString(R.string.saves_separate)) and hasClickAction())
        separate[0].assertIsNotSelected().performClick()
        separate[0].assertIsSelected()
        choice("DuckStation").assertIsNotSelected()
        separate[1].assertIsNotSelected()
        rule.onRoot().performKeyInput { pressKey(Key.ButtonX) }
        assertEquals(listOf(mapOf<String, String?>("/g/ff7" to null, "/g/hk" to "org.Eden Duo")), answers)
    }

    @Test
    fun theGamepadAnswersOrLeaves() {
        show()
        rule.onRoot().performKeyInput { pressKey(Key.ButtonX) }
        assertEquals(listOf(mapOf<String, String?>("/g/ff7" to "org.DuckStation", "/g/hk" to "org.Eden Duo")), answers)
        rule.onNode(hasText(context.getString(R.string.which_later)) and hasClickAction()).performClick()
        assertEquals(1, later)
    }

    @Test
    fun theSwitchForAllGamesTellsWhoShares() {
        val turned = mutableListOf<Boolean>()
        val row = EmulatorRow(null, "org.duck", "DuckStation", "1.0", 12, null, true, emptyList())
        rule.setContent {
            SaveHallaTheme {
                EmulatorsScreen(
                    EmulatorsUiState(listOf(row), emptyList(), emptyMap(), true, mapOf("org.duck" to listOf("ARMSX1"))),
                    EmulatorsActions(onSame = turned::add),
                )
            }
        }
        rule.onNodeWithText(context.getString(R.string.emu_shares, "ARMSX1")).assertExists()
        rule.onNode(hasText(context.getString(R.string.emu_same)) and hasClickAction()).performClick()
        assertEquals(listOf(false), turned)
    }
}
