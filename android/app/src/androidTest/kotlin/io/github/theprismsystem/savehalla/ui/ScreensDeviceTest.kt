package io.github.theprismsystem.savehalla.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.anyIntent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasData
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.UnknownNames
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.emulators.EmulatorRow
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsScreen
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsUiState
import io.github.theprismsystem.savehalla.ui.games.Candidate
import io.github.theprismsystem.savehalla.ui.games.WhichGameScreen
import io.github.theprismsystem.savehalla.ui.games.WhichGameUiState
import io.github.theprismsystem.savehalla.ui.settings.HelperCardState
import io.github.theprismsystem.savehalla.ui.settings.KOFI_URL
import io.github.theprismsystem.savehalla.ui.settings.LICENCES_TAG
import io.github.theprismsystem.savehalla.ui.settings.LicencesScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsActions
import io.github.theprismsystem.savehalla.ui.settings.SettingsScreen
import io.github.theprismsystem.savehalla.ui.settings.SettingsUiState
import io.github.theprismsystem.savehalla.ui.shell.EvenSegments
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.hamcrest.Matchers.allOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
    fun aHelperThatDidNotRestartSaysWhy() {
        var files = 0
        val settings = Settings(serverUrl = "https://romm.example", deviceId = "d1", starter = "su")
        val helper = HelperCardState(false, null, null, LaunchResult.NoReply("su"))
        val state = SettingsUiState(settings, "romm.example", helper, 0, now, now)
        rule.setContent { SaveHallaTheme { SettingsScreen(state, SettingsActions(onStartFile = { files++ })) } }
        val reason = hasText(text(R.string.helper_no_reply))
        if (!rule.onNode(reason).isDisplayed()) {
            rule.onNode(hasScrollAction()).performScrollToNode(reason)
        }
        rule.onNode(reason).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.starter_script)).performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertEquals(1, files) }
    }

    @Test
    fun stoppedHelperFromTheStartFileSaysHowToStartIt() {
        val settings = Settings(serverUrl = "https://romm.example", deviceId = "d1", starter = StartFile.STARTER)
        val state = SettingsUiState(settings, "romm.example", HelperCardState(false, null, null), 0, now, now)
        rule.setContent { SaveHallaTheme { SettingsScreen(state, SettingsActions()) } }
        val steps =
            hasText(
                InstrumentationRegistry.getInstrumentation().targetContext.getString(
                    R.string.helper_needs_tap_here,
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
    fun allEmulatorsTurnOnAtOnce() {
        val off = EmulatorRow(null, "org.ppsspp.ppsspp", "PPSSPP", "1.20", null, null, false, emptyList())
        var rows by mutableStateOf(listOf(off, off.copy(pkg = "b", watched = true)))
        var all = 0
        rule.setContent {
            SaveHallaTheme {
                EmulatorsScreen(
                    EmulatorsUiState(rows, emptyList(), emptyMap()),
                    EmulatorsActions(onWatchAll = { all++ }),
                )
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.onNodeWithText(context.getString(R.string.emu_on, 1, 2)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.emu_turn_on_all)).performClick()
        rule.runOnIdle { assertEquals(1, all) }
        rows = rows.map { it.copy(watched = true) }
        rule.onNodeWithText(text(R.string.emu_turn_on_all)).assertDoesNotExist()
    }

    @Test
    fun anEmulatorNamesTheSavesOfGamesItDoesNotKnow() {
        val names = UnknownNames((1..7).map { "Game $it" }, listOf("Mario"))
        val row = EmulatorRow(null, "a", "RetroArch", "1.20", null, null, true, emptyList(), unknown = names)
        rule.setContent {
            SaveHallaTheme {
                EmulatorsScreen(
                    EmulatorsUiState(listOf(row), emptyList(), emptyMap()),
                    EmulatorsActions(),
                )
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val some = "Game 1, Game 2, Game 3, Game 4, Game 5"
        val shown = context.resources.getQuantityString(R.plurals.names_and_more, 2, some, 2)
        rule.onNodeWithText(context.getString(R.string.emu_without_game, shown)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.emu_other_systems, "Mario")).assertExists()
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
    fun retroArchNamesTheSystemsThatStayOnTheDevice() {
        val definition = DefinitionLoader.loadAll().first { it.id == "retroarch" }
        val row = EmulatorRow(definition, "com.retroarch", "RetroArch", "1.22", 3, null, true, emptyList())
        rule.setContent {
            SaveHallaTheme {
                EmulatorsScreen(EmulatorsUiState(listOf(row), emptyList(), emptyMap()), EmulatorsActions())
            }
        }
        rule.onNodeWithText("SNES, NES", substring = true).assertIsDisplayed()
    }

    @Test
    fun choicesThatDoNotFitAreUnderEachOther() {
        val labels = listOf("Always show", "Only when needed")
        var chosen = 0
        var width by mutableStateOf(NARROW)
        rule.setContent {
            SaveHallaTheme { Box(Modifier.requiredWidth(width)) { EvenSegments(labels, 0) { chosen = it } } }
        }

        fun tops() = labels.map { rule.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertTrue(tops()[0] < tops()[1])
        rule.onNodeWithText(labels[1]).performClick()
        rule.runOnIdle {
            assertEquals(1, chosen)
            width = WIDE
        }
        assertEquals(tops()[0], tops()[1])
    }

    @Test
    fun licencesOpenFromSettings() {
        var opened = 0
        val settings = Settings(serverUrl = "https://romm.example", deviceId = "d1")
        val state = SettingsUiState(settings, "romm.example", HelperCardState(true, "su", now), 0, now, now)
        rule.setContent { SaveHallaTheme { SettingsScreen(state, SettingsActions(onLicences = { opened++ })) } }
        scrollTo(R.string.settings_licences)
        rule.onNodeWithText(text(R.string.settings_licences)).performClick()
        rule.runOnIdle { assertEquals(1, opened) }
    }

    @Test
    fun theLicencesPageHasTheSourceOfSigil() {
        var closed = 0
        rule.setContent { SaveHallaTheme { LicencesScreen { closed++ } } }
        val source = hasText("https://github.com/rommapp/argosy-sigil/tree/", substring = true)
        rule.waitUntil {
            rule
                .onAllNodesWithText(
                    "SaveHalla contains",
                    substring = true,
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        rule.onNodeWithTag(LICENCES_TAG).performScrollToNode(source)
        rule.onNode(source).assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BUTTON_B)
        rule.runOnIdle { assertEquals(1, closed) }
    }

    private companion object {
        val NARROW = 190.dp
        val WIDE = 400.dp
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
}
