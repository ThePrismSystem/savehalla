package io.github.theprismsystem.savehalla.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.games.GameFilter
import io.github.theprismsystem.savehalla.core.games.GameRow
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.ui.games.GamesActions
import io.github.theprismsystem.savehalla.ui.games.GamesScreen
import io.github.theprismsystem.savehalla.ui.games.GamesUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import io.github.theprismsystem.savehalla.ui.versions.CopyRow
import io.github.theprismsystem.savehalla.ui.versions.VersionRow
import io.github.theprismsystem.savehalla.ui.versions.VersionsActions
import io.github.theprismsystem.savehalla.ui.versions.VersionsMessage
import io.github.theprismsystem.savehalla.ui.versions.VersionsScreen
import io.github.theprismsystem.savehalla.ui.versions.VersionsUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VersionsScreenDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun restoreAsksFirstAndShowsTheResult() {
        val restored = mutableListOf<Int>()
        var state by mutableStateOf(
            VersionsUiState(
                "Kirby Air Ride",
                listOf(
                    VersionRow(7, 1_766_400_000_000L, "Living room", true),
                    VersionRow(5, 1_766_300_000_000L, null, false),
                ),
            ),
        )
        rule.setContent {
            SaveHallaTheme {
                VersionsScreen(state, VersionsActions(onRestore = { restored += it }))
            }
        }
        rule.onNodeWithText(context.getString(R.string.versions_title, "Kirby Air Ride")).assertIsDisplayed()
        rule.onNodeWithText("Living room", substring = true).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.versions_slot_shared), substring = true).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.versions_slot_own), substring = true).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.this_device), substring = true).assertIsDisplayed()
        rule.onAllNodesWithText(context.getString(R.string.versions_restore)).onFirst().performClick()
        assertEquals(emptyList<Int>(), restored)
        rule.onNodeWithText(context.getString(R.string.versions_confirm_body)).assertIsDisplayed()
        rule.onNode(hasText(context.getString(R.string.versions_restore)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf(7), restored)
        state = state.copy(message = VersionsMessage.Restored)
        rule.onNodeWithText(context.getString(R.string.versions_restored)).assertIsDisplayed()
        state = state.copy(message = VersionsMessage.Running("Dolphin"))
        rule.onNodeWithText(context.getString(R.string.versions_running, "Dolphin")).assertIsDisplayed()
    }

    @Test
    fun gameWithNoSavesInRommSaysSo() {
        rule.setContent { SaveHallaTheme { VersionsScreen(VersionsUiState("Quest", emptyList()), VersionsActions()) } }
        rule.onNodeWithText(context.getString(R.string.versions_empty)).assertIsDisplayed()
    }

    @Test
    fun safetyCopyRestoresWithoutRomm() {
        val restored = mutableListOf<String>()
        val state =
            VersionsUiState(
                "Quest",
                emptyList(),
                VersionsMessage.Unreachable,
                listOf(CopyRow("save", 1_766_400_000_000L, null), CopyRow("state", 1_766_300_000_000L, 2)),
            )
        rule.setContent {
            SaveHallaTheme { VersionsScreen(state, VersionsActions(onRestoreCopy = { restored += it })) }
        }
        rule.onNodeWithText(context.getString(R.string.versions_copies_title)).assertIsDisplayed()
        rule.onNodeWithText("slot 2", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText(context.getString(R.string.versions_restore)).onFirst().performClick()
        rule.onNodeWithText(context.getString(R.string.versions_confirm_copy_body)).assertIsDisplayed()
        assertEquals(emptyList<String>(), restored)
        rule.onNode(hasText(context.getString(R.string.versions_restore)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("save"), restored)
    }

    @Test
    fun rommOutOfReachSaysSo() {
        rule.setContent {
            SaveHallaTheme {
                VersionsScreen(
                    VersionsUiState("Quest", emptyList(), VersionsMessage.Unreachable),
                    VersionsActions(),
                )
            }
        }
        rule.onNodeWithText(context.getString(R.string.versions_unreachable)).assertIsDisplayed()
    }

    @Test
    fun refusedSignInSaysToSignInAgain() {
        rule.setContent {
            SaveHallaTheme {
                VersionsScreen(VersionsUiState("Quest", emptyList(), VersionsMessage.SignIn), VersionsActions())
            }
        }
        rule.onNodeWithText(context.getString(R.string.versions_sign_in)).assertIsDisplayed()
    }

    @Test
    fun matchedGameOpensItsVersions() {
        val opened = mutableListOf<Pair<String, String?>>()
        val rom = CatalogRom(4, "Kirby Air Ride", "kirby.rvz", "ngc", null, emptyList(), null, emptySet())
        val matched = MatchResult.Matched(rom, MatchedBy.HASH)
        // Two emulators can have a save of one game.
        val rows =
            listOf("Dolphin", "Ishiiruka").map {
                GameRow("/roms/gc/kirby.rvz", "Kirby Air Ride", it, matched, pkg = "org.$it")
            }
        rule.setContent {
            SaveHallaTheme {
                GamesScreen(
                    GamesUiState(GameFilter.ALL, rows, emptyMap()),
                    GamesActions(onVersions = { path, pkg -> opened += path to pkg }),
                )
            }
        }
        rule.onNodeWithText(context.getString(R.string.games_versions), substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("Kirby Air Ride")[1].performClick()
        assertEquals(listOf<Pair<String, String?>>("/roms/gc/kirby.rvz" to "org.Ishiiruka"), opened)
    }
}
