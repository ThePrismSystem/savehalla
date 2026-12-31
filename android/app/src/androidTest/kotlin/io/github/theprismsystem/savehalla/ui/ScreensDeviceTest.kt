package io.github.theprismsystem.savehalla.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasData
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.emulators.EmulatorRow
import io.github.theprismsystem.savehalla.core.games.GameFilter
import io.github.theprismsystem.savehalla.core.games.GameList
import io.github.theprismsystem.savehalla.core.games.GameRow
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsScreen
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsUiState
import io.github.theprismsystem.savehalla.ui.games.Candidate
import io.github.theprismsystem.savehalla.ui.games.GamesActions
import io.github.theprismsystem.savehalla.ui.games.GamesScreen
import io.github.theprismsystem.savehalla.ui.games.GamesUiState
import io.github.theprismsystem.savehalla.ui.games.WhichGameScreen
import io.github.theprismsystem.savehalla.ui.games.WhichGameUiState
import io.github.theprismsystem.savehalla.ui.settings.HelperCardState
import io.github.theprismsystem.savehalla.ui.settings.KOFI_URL
import io.github.theprismsystem.savehalla.ui.settings.SettingsActions
import io.github.theprismsystem.savehalla.ui.settings.SettingsScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsUiState
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.hamcrest.Matchers.allOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class ScreensDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private val now = 1_766_400_000_000L

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun which(
        candidates: List<Candidate> =
            listOf(
                Candidate(2, "Pokemon XD", "Nintendo GameCube", "USA", "xd.rvz"),
                Candidate(3, "Pokemon XG", "Nintendo GameCube", null, "xg.rvz"),
            ),
    ): MutableList<Int?> {
        val answers = mutableListOf<Int?>()
        rule.setContent {
            SaveHallaTheme {
                WhichGameScreen(
                    WhichGameUiState("/g/xg.rvz", "xg.rvz", candidates),
                    { answers += it },
                    {},
                )
            }
        }
        return answers
    }

    private fun settings(
        signOuts: MutableList<Unit> = mutableListOf(),
        folderError: Boolean = false,
        emulatorFolders: List<Pair<String, String>> = emptyList(),
        gameFolders: List<String> = emptyList(),
        unreadable: Set<String> = emptySet(),
    ) {
        rule.setContent {
            var current by remember {
                mutableStateOf(Settings(serverUrl = "https://romm.example", deviceId = "d1", gameFolders = gameFolders))
            }
            val state =
                SettingsUiState(
                    current,
                    "romm.example",
                    HelperCardState(true, "su", now),
                    2,
                    now,
                    now,
                    folderError,
                    emulatorFolders,
                    unreadableFolders = unreadable,
                )
            val actions =
                SettingsActions(
                    onNotification = { current = current.copy(notification = it) },
                    onMode = { current = current.copy(mode = it) },
                    onSignOut = { signOuts += Unit },
                )
            SaveHallaTheme { SettingsScreen(state, actions) }
        }
    }

    private fun scrollTo(id: Int) = rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(id)))

    @Test
    fun stoppedHelperFromTheStartFileSaysHowToStartIt() {
        val settings = Settings(serverUrl = "https://romm.example", deviceId = "d1", starter = StartFile.STARTER)
        val state = SettingsUiState(settings, "romm.example", HelperCardState(false, null, null), 0, now, now)
        rule.setContent { SaveHallaTheme { SettingsScreen(state, SettingsActions()) } }
        val steps =
            hasText(
                InstrumentationRegistry.getInstrumentation().targetContext.getString(
                    R.string.helper_start_script,
                    StartFile.PATH,
                ),
            )
        // A narrow screen lists the card with the settings, where it can be below the edge.
        if (!rule.onNode(steps).isDisplayed()) {
            rule.onNode(hasScrollAction()).performScrollToNode(steps)
        }
        rule.onNode(steps).assertIsDisplayed()
    }

    @Test
    fun pickingACandidateCallsBackWithItsId() {
        val answers = which()
        rule.onNodeWithText("Pokemon XG").performClick()
        rule.runOnIdle { assertEquals(listOf<Int?>(3), answers) }
    }

    @Test
    fun fileThatSharesItsGameIsAskedAboutWithThatGame() {
        val answers = which(listOf(Candidate(2, "Pokemon XD", "Nintendo GameCube", "USA", "xd.rvz")))
        val body =
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext
                .getString(R.string.which_body_shared, "xg.rvz")
        rule.onNodeWithText(body).assertIsDisplayed()
        rule.onNodeWithText("Pokemon XD").performClick()
        rule.runOnIdle { assertEquals(listOf<Int?>(2), answers) }
    }

    @Test
    fun notInRommCallsBackWithNull() {
        val answers = which()
        rule.onNodeWithText(text(R.string.which_not_in_romm)).performClick()
        rule.runOnIdle { assertEquals(listOf<Int?>(null), answers) }
    }

    @Test
    fun settingsListsTheFoldersEmulatorsName() {
        settings(emulatorFolders = listOf("/storage/emulated/0/Games/GC" to "Dolphin"))
        scrollTo(R.string.settings_folders_emulators)
        rule.onNodeWithText(text(R.string.settings_folders_emulators)).assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("/storage/emulated/0/Games/GC · Dolphin"))
        rule.onNodeWithText("/storage/emulated/0/Games/GC · Dolphin").assertIsDisplayed()
    }

    @Test
    fun folderThatCantBeReadSaysSo() {
        settings(
            gameFolders = listOf("/storage/1234-5678/Games", "/storage/emulated/0/Games"),
            unreadable = setOf("/storage/1234-5678/Games"),
        )
        scrollTo(R.string.settings_folder_unreadable)
        // Only under the folder that couldn't be read.
        rule.onAllNodesWithText(text(R.string.settings_folder_unreadable)).assertCountEquals(1)
    }

    @Test
    fun settingsSwitchesToTwoWay() {
        settings()
        rule.onNodeWithText(text(R.string.mode_backup_detail)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.mode_two_way)).performClick()
        rule.onNodeWithText(text(R.string.mode_two_way_detail)).assertIsDisplayed()
    }

    @Test
    fun notificationOptionShowsItsHelpText() {
        settings()
        rule.onNodeWithText(text(R.string.settings_notification_always_help)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.settings_notification_when_needed)).performClick()
        rule.onNodeWithText(text(R.string.settings_notification_when_needed_help)).assertIsDisplayed()
    }

    @Test
    fun signOutAsksFirstAndNamesTheConsequence() {
        val signOuts = mutableListOf<Unit>()
        settings(signOuts)
        scrollTo(R.string.action_sign_out)
        rule.onNodeWithText(text(R.string.action_sign_out)).performClick()
        rule.onNodeWithText(text(R.string.sign_out_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.sign_out_body)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, signOuts.size) }
        rule.onNode(hasText(text(R.string.action_sign_out)) and hasAnyAncestor(isDialog())).performClick()
        rule.runOnIdle { assertEquals(1, signOuts.size) }
    }

    @Test
    fun folderErrorNamesTheProblem() {
        settings(folderError = true)
        scrollTo(R.string.err_folder_location)
        rule.onNodeWithText(text(R.string.err_folder_location)).assertIsDisplayed()
    }

    @Test
    fun gameWithoutACoreSaysToPlayItInRetroArch() {
        val row = GameRow("/roms/gba/Quest.gba", "Quest", "RetroArch", MatchResult.NotInRomm, noCore = true)
        rule.setContent {
            SaveHallaTheme { GamesScreen(GamesUiState(GameFilter.ALL, listOf(row), emptyMap()), GamesActions()) }
        }
        rule.onNodeWithText(text(R.string.games_no_core)).assertIsDisplayed()
    }

    @Test
    fun gamesThatCantBeBackedUpSayWhy() {
        val reasons =
            mapOf(
                LeftOut.NO_ID to R.string.games_no_id,
                LeftOut.HISTORY_UNREADABLE to R.string.games_history_unreadable,
                LeftOut.NO_CORE_INFO to R.string.games_no_core_info,
            )
        val rows =
            reasons.keys.map {
                GameRow("/roms/${it.name}", it.name, "Emulator", MatchResult.NotInRomm, leftOut = it)
            }
        rule.setContent {
            SaveHallaTheme { GamesScreen(GamesUiState(GameFilter.ALL, rows, emptyMap()), GamesActions()) }
        }
        reasons.values.forEach { rule.onNodeWithText(text(it)).assertIsDisplayed() }
    }

    @Test
    fun noGameIsSaidToBeInRommBeforeItsGamesAreRead() {
        val unread = GamesUiState(GameFilter.NOT_IN_ROMM, emptyList(), emptyMap(), rommRead = false)
        rule.setContent { SaveHallaTheme { GamesScreen(unread, GamesActions()) } }
        rule.onNodeWithText(text(R.string.games_romm_not_read)).assertIsDisplayed()
    }

    @Test
    fun retroArchThatSyncsItselfSaysSo() {
        val row =
            EmulatorRow(
                null,
                "com.retroarch.aarch64",
                "RetroArch",
                "1.20",
                3,
                null,
                true,
                emptyList(),
                syncsItself = true,
            )
        rule.setContent {
            SaveHallaTheme {
                EmulatorsScreen(
                    EmulatorsUiState(listOf(row), emptyList(), emptyMap()),
                    EmulatorsActions(),
                )
            }
        }
        rule.onNodeWithText(text(R.string.emulators_syncs_itself)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.emulators_syncs_itself_detail)).assertIsDisplayed()
    }

    @Test
    fun anEmulatorSaysWhichSavesHaveNoGameFile() {
        val row = EmulatorRow(null, "org.ppsspp.ppsspp", "PPSSPP", "1.20", null, null, true, emptyList())
        val titles = listOf("Daxter", "Patapon", "Lumines")
        val rows = listOf(row.copy(withoutFile = titles), row.copy(pkg = "b", withoutFile = titles.take(1)))
        rule.setContent {
            SaveHallaTheme { EmulatorsScreen(EmulatorsUiState(rows, emptyList(), emptyMap()), EmulatorsActions()) }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val more = context.resources.getQuantityString(R.plurals.emu_without_file_more, 2, "Daxter", 2)
        rule.onNodeWithText(more).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.emu_without_file, "Daxter")).assertIsDisplayed()
        // Nothing is counted before SaveHalla has looked.
        rule.onAllNodesWithText(context.getString(R.string.emu_row_version, "1.20"))[0].assertIsDisplayed()
    }

    @Test
    fun thePlayerCanHaveNewGamesLookedFor() {
        var looks = 0
        val settings = Settings(serverUrl = "https://romm.example", deviceId = "d1")
        val state = SettingsUiState(settings, "romm.example", HelperCardState(true, "su", now), 0, now, now)
        rule.setContent { SaveHallaTheme { SettingsScreen(state, SettingsActions(onLookAgain = { looks++ })) } }
        scrollTo(R.string.action_look_again)
        rule.onNodeWithText(text(R.string.action_look_again)).performClick()
        rule.runOnIdle { assertEquals(1, looks) }
    }

    @Test
    fun emptyGamesShowsAddFolder() {
        var adds = 0
        rule.setContent {
            SaveHallaTheme {
                GamesScreen(
                    GamesUiState(GameFilter.ALL, emptyList(), emptyMap()),
                    GamesActions(onAddFolder = { adds++ }),
                )
            }
        }
        rule.onNodeWithText(text(R.string.games_empty)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_add_folder)).performClick()
        rule.runOnIdle { assertEquals(1, adds) }
    }

    @Test
    fun kofiRowOpensTheKofiPage() {
        Intents.init()
        try {
            intending(anyIntent()).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            settings()
            scrollTo(R.string.settings_support)
            rule.onNodeWithText(text(R.string.settings_support)).performClick()
            intended(allOf(hasAction(Intent.ACTION_VIEW), hasData(Uri.parse(KOFI_URL))))
        } finally {
            Intents.release()
        }
    }

    @Test
    fun aSaveOfTwoEmulatorsNamesBoth() {
        val group = "Asterwake + Peanuts Native"
        val rows = listOf(GameRow("/s/a.nsp", "Quest", group, null, pkg = "org.a", sharesSave = true))
        rule.setContent {
            SaveHallaTheme { GamesScreen(GamesUiState(GameFilter.ALL, rows, emptyMap()), GamesActions()) }
        }
        rule.onNodeWithText(text(R.string.games_same_save).format(group)).assertIsDisplayed()
    }

    @Test
    fun gamesAreInGroupsByConsole() {
        val rows =
            listOf(
                GameRow("/g/a", "Hades", "Eden", MatchResult.NotInRomm, console = "Nintendo Switch"),
                GameRow("/g/b", "Okami", "ARMSX2", MatchResult.NotInRomm, console = "PlayStation 2"),
                GameRow("/g/c", "Mystery", "RetroArch", MatchResult.Several(emptyList())),
            )
        var filter by mutableStateOf(GameFilter.ALL)
        rule.setContent {
            SaveHallaTheme {
                GamesScreen(GamesUiState(filter, GameList.filtered(rows, filter), emptyMap()), GamesActions())
            }
        }
        rule.onNodeWithText("Hades").assertDoesNotExist()
        rule.onNodeWithText(text(R.string.group_other)).assertIsDisplayed()
        rule.onNodeWithText("Nintendo Switch").performClick()
        rule.onNodeWithText("Hades").assertIsDisplayed()
        rule.onNodeWithText("Eden", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Okami").assertDoesNotExist()
        // The tap left the focus there, for the gamepad.
        rule.onNodeWithText("Nintendo Switch").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.onNodeWithText("Hades").assertDoesNotExist()
        // A filter shows what it found.
        rule.runOnIdle { filter = GameFilter.NOT_IN_ROMM }
        rule.onNodeWithText("Hades").assertIsDisplayed()
        rule.onNodeWithText("Okami").assertIsDisplayed()
    }
}
