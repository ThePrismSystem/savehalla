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
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.retroarch.CoreChoice
import io.github.theprismsystem.savehalla.ui.games.WhichCoreScreen
import io.github.theprismsystem.savehalla.ui.games.WhichCoreUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class WhichCoreScreenDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val answers = mutableListOf<Pair<String, Boolean>>()
    private var later = 0
    private val state =
        WhichCoreUiState(
            GameKey("ra", "/g/Quest.z64"),
            "Quest",
            "Nintendo 64",
            listOf(
                CoreChoice("mupen64plus_next_gles3", "Mupen64Plus-Next GLES3"),
                CoreChoice("parallel_n64", "ParaLLEl N64"),
            ),
        )

    private fun show() =
        rule.setContent {
            SaveHallaTheme {
                WhichCoreScreen(state, { core, all -> answers += core to all }, { later++ })
            }
        }

    @Test
    fun thePlayerPicksACoreForTheGame() {
        show()
        rule.onNodeWithText(context.getString(R.string.core_body, "Quest")).assertIsDisplayed()
        rule.onNode(hasText("Mupen64Plus-Next GLES3") and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasText("ParaLLEl N64") and hasClickAction()).performScrollTo().performClick()
        assertEquals(listOf("parallel_n64" to false), answers)
    }

    @Test
    fun theAnswerCanCountForTheSystem() {
        show()
        rule
            .onNodeWithText(context.getString(R.string.core_for_all, "Nintendo 64"))
            .performScrollTo()
            .performClick()
        rule.onNode(hasText("Mupen64Plus-Next GLES3") and hasClickAction()).performScrollTo().performClick()
        assertEquals(listOf("mupen64plus_next_gles3" to true), answers)
        rule.onNodeWithText(context.getString(R.string.which_later)).performScrollTo().performClick()
        assertEquals(1, later)
    }
}
