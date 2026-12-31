package io.github.theprismsystem.savehalla.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.ui.settings.HelperCardState
import io.github.theprismsystem.savehalla.ui.settings.SettingsActions
import io.github.theprismsystem.savehalla.ui.settings.SettingsScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsUiState
import io.github.theprismsystem.savehalla.ui.settings.UploadGamesUi
import io.github.theprismsystem.savehalla.ui.settings.UploadSignInScreen
import io.github.theprismsystem.savehalla.ui.setup.SetupActions
import io.github.theprismsystem.savehalla.ui.setup.SignInUi
import io.github.theprismsystem.savehalla.ui.status.NeedsAnswer
import io.github.theprismsystem.savehalla.ui.status.StatusActions
import io.github.theprismsystem.savehalla.ui.status.StatusScreen
import io.github.theprismsystem.savehalla.ui.status.StatusUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The game upload setting, its sign-in, and what the screens say about uploads. */
@RunWith(AndroidJUnit4::class)
class UploadsDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = 1_766_400_000_000L

    private fun settings(
        uploads: UploadGamesUi,
        onUploadGames: (Boolean) -> Unit = {},
    ) {
        val state =
            SettingsUiState(
                Settings(),
                "romm.example",
                HelperCardState(true, "su", now),
                0,
                now,
                now,
                uploads = uploads,
            )
        rule.setContent { SaveHallaTheme { SettingsScreen(state, SettingsActions(onUploadGames = onUploadGames)) } }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(context.getString(R.string.settings_upload_games)))
    }

    @Test
    fun turningUploadsOnAsksTheViewModel() {
        val asked = mutableListOf<Boolean>()
        settings(UploadGamesUi()) { asked += it }
        val row =
            rule.onNode(
                isToggleable() and hasText(context.getString(R.string.settings_upload_games)),
            )
        row.assertIsOff()
        rule.onNodeWithText(context.getString(R.string.settings_upload_games_detail)).assertIsDisplayed()
        row.performClick()
        assertEquals(listOf(true), asked)
    }

    @Test
    fun uploadsRommRefusedSayWhy() {
        settings(UploadGamesUi(refused = true))
        rule.onNodeWithText(context.getString(R.string.settings_upload_games_refused)).assertIsDisplayed()
    }

    @Test
    fun uploadSignInSaysWhyAndCanBeClosed() {
        var closed = false
        rule.setContent {
            SaveHallaTheme {
                UploadSignInScreen(SignInUi.Address("https://romm.example"), SetupActions(), {
                    closed =
                        true
                })
            }
        }
        rule.onNodeWithText(context.getString(R.string.settings_upload_games_signin)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        assertEquals(true, closed)
    }

    @Test
    fun gameRommLacksSaysWhereItsUploadStands() {
        fun missing(
            title: String,
            upload: UploadNote,
        ) = StatusRow("/roms/$title", null, title, "mGBA", RowKind.NOT_IN_ROMM, null, null, upload = upload)
        val rows =
            mapOf(
                missing("Quest", UploadNote.WaitingForScan) to
                    context.getString(R.string.upload_waiting_for_scan, "Quest"),
                missing("Disc", UploadNote.NoPlatform("ps2")) to
                    context.getString(R.string.upload_no_platform, "ps2", "Disc"),
                missing("Big", UploadNote.Failed("RomM answered 413", again = false)) to
                    context.getString(R.string.upload_failed, "Big", "RomM answered 413"),
            )
        val state = StatusUiState(Summary.LeftOut(3), emptyList(), rows.keys.toList(), emptyMap(), false, now, now)
        rule.setContent { SaveHallaTheme { StatusScreen(state, StatusActions()) } }
        rows.forEach { (row, note) ->
            rule.onNode(hasText(row.title) and SemanticsMatcher.keyIsDefined(NeedsAnswer)).performClick()
            rule.onNodeWithText(note).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun statusSaysWhichGameIsUploading() {
        val state =
            StatusUiState(
                Summary.AllInRomm,
                emptyList(),
                emptyList(),
                emptyMap(),
                false,
                now,
                now,
                uploadingGame = "Quest",
            )
        rule.setContent { SaveHallaTheme { StatusScreen(state, StatusActions()) } }
        rule.onNodeWithText(context.getString(R.string.upload_progress, "Quest")).assertIsDisplayed()
    }
}
