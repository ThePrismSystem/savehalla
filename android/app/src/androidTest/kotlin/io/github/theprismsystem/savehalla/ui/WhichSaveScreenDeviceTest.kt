package io.github.theprismsystem.savehalla.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.CardSave
import io.github.theprismsystem.savehalla.ui.games.SaveOwner
import io.github.theprismsystem.savehalla.ui.games.WhichSaveScreen
import io.github.theprismsystem.savehalla.ui.games.WhichSaveUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class WhichSaveScreenDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val answers = mutableListOf<String?>()
    private val state =
        WhichSaveUiState(
            CardSave("ra", "genesis_plus_gx", "segacd", "LUNAR______"),
            "Sega CD",
            listOf(SaveOwner("/g/Lunar (USA).chd", "Lunar"), SaveOwner("/g/Sonic CD.chd", "Sonic CD")),
        )

    private fun show(state: WhichSaveUiState) =
        rule.setContent { SaveHallaTheme { WhichSaveScreen(state, { answers += it }, {}) } }

    private fun tap(text: String) = rule.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    @Test
    fun thePlayerPicksTheGameOfASave() {
        show(state)
        rule.onNodeWithText(context.getString(R.string.save_body, "LUNAR", "Sega CD")).assertIsDisplayed()
        tap("Sonic CD")
        tap(context.getString(R.string.save_none))
        assertEquals(listOf("/g/Sonic CD.chd", null), answers.toList())
    }

    @Test
    fun aGameThatHasTheSaveSaysSo() {
        show(state.copy(owners = state.owners.map { it.copy(current = it.title == "Lunar") }))
        rule.onNodeWithText(context.getString(R.string.save_current)).assertExists()
        rule.onNodeWithText(context.getString(R.string.save_none)).assertDoesNotExist()
        tap("Sonic CD")
        assertEquals(listOf<String?>("/g/Sonic CD.chd"), answers.toList())
    }
}
