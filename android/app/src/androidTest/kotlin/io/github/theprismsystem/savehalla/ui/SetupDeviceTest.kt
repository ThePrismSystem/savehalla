package io.github.theprismsystem.savehalla.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.data.FoundData
import io.github.theprismsystem.savehalla.core.library.ScanProgress
import io.github.theprismsystem.savehalla.core.match.CatalogProgress
import io.github.theprismsystem.savehalla.core.romm.DeviceCode
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.setup.EmulatorProgress
import io.github.theprismsystem.savehalla.core.setup.FirstSync
import io.github.theprismsystem.savehalla.core.setup.SetupStep
import io.github.theprismsystem.savehalla.core.setup.SyncPhase
import io.github.theprismsystem.savehalla.core.signin.ServerCheckResult
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsActions
import io.github.theprismsystem.savehalla.ui.setup.DataActions
import io.github.theprismsystem.savehalla.ui.setup.DataUi
import io.github.theprismsystem.savehalla.ui.setup.GamesUi
import io.github.theprismsystem.savehalla.ui.setup.HelperUi
import io.github.theprismsystem.savehalla.ui.setup.SetupActions
import io.github.theprismsystem.savehalla.ui.setup.SetupFlow
import io.github.theprismsystem.savehalla.ui.setup.SetupUiState
import io.github.theprismsystem.savehalla.ui.setup.SignInUi
import io.github.theprismsystem.savehalla.ui.theme.SaveHallaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class SetupDeviceTest {
    @get:Rule
    val rule = createComposeRule()

    private fun text(
        id: Int,
        vararg args: Any,
    ) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun state(
        step: SetupStep,
        signIn: SignInUi = SignInUi.Address(""),
        helper: HelperUi = HelperUi(listOf("su")),
    ) = SetupUiState(
        step,
        signIn,
        helper,
        GamesUi(filesAccess = false, folders = emptyList(), folderError = false),
        canContinue = true,
    )

    private fun show(
        state: SetupUiState,
        actions: SetupActions = SetupActions(),
    ) {
        rule.setContent { SaveHallaTheme { SetupFlow(state, actions, null, EmulatorsActions()) } }
    }

    @Test
    fun addressErrorsUseCopy() {
        // A stand-in for the server check, answering each Continue with the next result.
        val answers =
            ArrayDeque(
                listOf(
                    ServerCheckResult.Unreachable,
                    ServerCheckResult.NotRomm,
                    ServerCheckResult.TooOld("5.4.1"),
                    ServerCheckResult.Refused("RomM answered 403: Device sign-in is turned off"),
                    ServerCheckResult.Untrusted,
                    ServerCheckResult.Elsewhere("https://www.romm.lan/"),
                    ServerCheckResult.Lacks(listOf("assets.write", "roms.read")),
                    ServerCheckResult.NotKept,
                ),
            )
        rule.setContent {
            var signIn by remember { mutableStateOf<SignInUi>(SignInUi.Address("romm.lan")) }
            val actions =
                SetupActions(
                    onAddress = { signIn = SignInUi.Address(it) },
                    onCheck = { signIn = SignInUi.Address((signIn as SignInUi.Address).text, answers.removeFirst()) },
                )
            SaveHallaTheme { SetupFlow(state(SetupStep.SIGN_IN, signIn), actions, null, EmulatorsActions()) }
        }
        val go = rule.onNode(hasText(text(R.string.action_continue)) and hasClickAction())
        go.performClick()
        rule.onNodeWithText(text(R.string.err_unreachable, "romm.lan")).assertIsDisplayed()
        // Without an http address to offer, nothing asks about http.
        rule.onNodeWithText(text(R.string.action_use_http)).assertDoesNotExist()
        go.performClick()
        rule.onNodeWithText(text(R.string.err_not_romm, "romm.lan")).assertIsDisplayed()
        go.performClick()
        rule.onNodeWithText(text(R.string.err_old_romm, "5.4.1")).assertIsDisplayed()
        // RomM answered and said no: that isn't shown as RomM being out of reach.
        go.performClick()
        rule
            .onNodeWithText(text(R.string.err_refused, "RomM answered 403: Device sign-in is turned off"))
            .assertIsDisplayed()
        go.performClick()
        rule.onNodeWithText(text(R.string.err_untrusted, "romm.lan")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_use_http)).assertDoesNotExist()
        go.performClick()
        rule
            .onNodeWithText(text(R.string.err_elsewhere, "romm.lan", "https://www.romm.lan/"))
            .assertIsDisplayed()
        go.performClick()
        rule.onNodeWithText(text(R.string.err_lacks, "assets.write, roms.read")).assertIsDisplayed()
        go.performClick()
        rule.onNodeWithText(text(R.string.err_not_kept)).assertIsDisplayed()
    }

    @Test
    fun httpsFailureAsksBeforeHttp() {
        var tried = false
        show(
            state(
                SetupStep.SIGN_IN,
                SignInUi.Address("romm.lan", ServerCheckResult.Unreachable, httpOffer = "http://romm.lan/"),
            ),
            SetupActions(onUseHttp = { tried = true }),
        )
        rule.onNodeWithText(text(R.string.signin_http_question, "romm.lan")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.err_unreachable, "romm.lan")).assertDoesNotExist()
        assertFalse(tried)
        rule.onNodeWithText(text(R.string.action_use_http)).performClick()
        assertTrue(tried)
    }

    @Test
    fun confirmingTheAddressClosesTheKeyboard() {
        val calls = mutableListOf<String>()
        val keyboard =
            object : SoftwareKeyboardController {
                override fun show() = Unit

                override fun hide() {
                    calls += "hide"
                }
            }
        rule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                SaveHallaTheme {
                    val typed = state(SetupStep.SIGN_IN, SignInUi.Address("romm.lan"))
                    SetupFlow(typed, SetupActions(onCheck = { calls += "check" }), null, EmulatorsActions())
                }
            }
        }
        rule.onNode(hasSetTextAction()).performImeAction()
        assertEquals(listOf("hide", "check"), calls)
        rule.onNodeWithText(text(R.string.action_continue)).performClick()
        assertEquals(listOf("hide", "check", "hide", "check"), calls)
    }

    @Test
    fun codeAndQrShown() {
        val code = DeviceCode("device-1", "WXYZ-1234", "/pair?code=WXYZ-1234", expiresIn = 600, interval = 5)
        show(state(SetupStep.SIGN_IN, SignInUi.Code(code, "https://romm.example/pair?code=WXYZ-1234")))
        // RomM's page takes the code from the link and has no box to type it in.
        rule.onNodeWithText("WXYZ-1234").assertDoesNotExist()
        rule
            .onNodeWithText(text(R.string.device_code_body, "https://romm.example/pair?code=WXYZ-1234"))
            .assertIsDisplayed()
        rule.onNodeWithContentDescription(text(R.string.device_code_qr_label)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.device_code_waiting)).assertIsDisplayed()
    }

    @Test
    fun expiredOffersNewCode() {
        var asked = 0
        show(state(SetupStep.SIGN_IN, SignInUi.Expired("https://romm.example/")), SetupActions(onNewCode = { asked++ }))
        rule.onNodeWithText(text(R.string.device_code_expired)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_new_code)).performClick()
        rule.runOnIdle { assertEquals(1, asked) }
    }

    @Test
    fun aDeviceWithoutSuIsToldToAllowSaveHallaFirst() {
        var starters by mutableStateOf<List<String>?>(null)
        rule.setContent {
            SaveHallaTheme {
                val shown = state(SetupStep.HELPER, helper = HelperUi(starters))
                SetupFlow(shown, SetupActions(), null, EmulatorsActions())
            }
        }
        val hint = rule.onNodeWithText(text(R.string.setup_allow_root))
        hint.assertDoesNotExist()
        starters = listOf("script")
        hint.assertIsDisplayed()
        starters = listOf("su", "script")
        hint.assertDoesNotExist()
        starters = listOf("thor", "script")
        hint.assertDoesNotExist()
    }

    @Test
    fun noRootMessage() {
        show(state(SetupStep.HELPER, helper = HelperUi(starters = emptyList())))
        rule.onNodeWithText(text(R.string.helper_no_root)).assertIsDisplayed()
        rule.onAllNodes(hasText(text(R.string.action_start_su)) and hasClickAction()).assertCountEquals(0)
    }

    @Test
    fun deniedMessage() {
        // A stand-in for the launcher: every start is denied.
        val started = mutableListOf<String>()
        rule.setContent {
            var helper by remember { mutableStateOf(HelperUi(listOf("thor", "su"))) }
            val actions =
                SetupActions(onStartHelper = {
                    started += it
                    helper = helper.copy(problem = LaunchResult.Denied)
                })
            SaveHallaTheme { SetupFlow(state(SetupStep.HELPER, helper = helper), actions, null, EmulatorsActions()) }
        }
        rule.onNodeWithText(text(R.string.action_start_su)).performClick()
        rule.onNodeWithText(text(R.string.helper_denied)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf("su"), started) }
    }

    @Test
    fun scriptStarterSaysWhereToRunTheStartFile() {
        val started = mutableListOf<String>()
        rule.setContent {
            var helper by remember { mutableStateOf(HelperUi(listOf("thor", "script"))) }
            val actions =
                SetupActions(onStartHelper = {
                    started += it
                    helper = helper.copy(problem = LaunchResult.NeedsPlayer(StartFile.PATH))
                })
            SaveHallaTheme { SetupFlow(state(SetupStep.HELPER, helper = helper), actions, null, EmulatorsActions()) }
        }
        rule.onNodeWithText(text(R.string.starter_script)).performClick()
        rule.onNodeWithText(text(R.string.setup_script_steps, StartFile.PATH)).assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf("script"), started) }
    }

    @Test
    fun startButtonOnlyOnLastStep() {
        var started = 0
        var step by mutableStateOf(SetupStep.SIGN_IN)
        rule.setContent {
            SaveHallaTheme { SetupFlow(state(step), SetupActions(onStart = { started++ }), null, EmulatorsActions()) }
        }
        val startButton = hasText(text(R.string.action_start_backing_up)) and hasClickAction()
        listOf(SetupStep.SIGN_IN, SetupStep.HELPER, SetupStep.GAMES, SetupStep.EMULATORS).forEach { earlier ->
            rule.runOnIdle { step = earlier }
            rule.onAllNodes(startButton).assertCountEquals(0)
        }
        rule.runOnIdle { step = SetupStep.START }
        rule.onAllNodes(startButton).assertCountEquals(1)
        rule.onNode(startButton).performClick()
        rule.runOnIdle { assertEquals(1, started) }
    }

    @Test
    fun theFirstStepOffersAFolderForTheData() {
        val pressed = mutableListOf<String>()
        val actions = DataActions(onKeepPrivate = { pressed += "private" }, onChoose = { pressed += "choose" })
        var data by mutableStateOf(DataUi(filesAccess = false))
        rule.setContent {
            SaveHallaTheme {
                SetupFlow(
                    state(SetupStep.DATA).copy(data = data),
                    SetupActions(data = actions),
                    null,
                    EmulatorsActions(),
                )
            }
        }
        rule.onNodeWithText(text(R.string.setup_data_private)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_choose_folder)).assertDoesNotExist()
        rule.runOnIdle { data = DataUi(filesAccess = true) }
        rule.onNodeWithText(text(R.string.action_choose_folder)).performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.action_keep_private)).performClick()
        rule.runOnIdle { assertEquals(listOf("choose", "private"), pressed) }
    }

    @Test
    fun dataAlreadyInTheFolderShowsItsServerFirst() {
        var restored = 0
        val found = FoundData(File("/storage/emulated/0/Backup"), "https://romm.example", "Thor", 3)
        val now = state(SetupStep.DATA).copy(data = DataUi(filesAccess = true, found = found))
        show(now, SetupActions(data = DataActions(onRestore = { restored++ })))
        rule.onNodeWithText(text(R.string.setup_data_restore, "https://romm.example")).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.action_restore_settings)).performScrollTo().performClick()
        rule.runOnIdle { assertEquals(1, restored) }
    }

    @Test
    fun theFirstSyncShowsHowFarItIs() {
        var sync by mutableStateOf(FirstSync(ScanProgress(300, 1200, reading = false), emulators = 3))
        rule.setContent {
            SaveHallaTheme {
                val now = state(SetupStep.FIRST_SYNC).copy(firstSync = sync)
                SetupFlow(now, SetupActions(), null, EmulatorsActions())
            }
        }
        rule.onNodeWithText("Checked 300 of 1200 files").assertIsDisplayed()
        rule.runOnIdle { sync = FirstSync(emulators = 3, synced = 1) }
        rule.onNodeWithText("Checked the saves of 1 of 3 emulators").assertIsDisplayed()
    }

    @Test
    fun setupStartsInTheChosenMode() {
        val chosen = mutableListOf<SyncMode>()
        var mode by mutableStateOf(SyncMode.BACKUP_ONLY)
        rule.setContent {
            SaveHallaTheme {
                SetupFlow(
                    state(SetupStep.START).copy(mode = mode),
                    SetupActions(onMode = { chosen += it }),
                    null,
                    EmulatorsActions(),
                )
            }
        }
        rule.onNodeWithText(text(R.string.setup_mode_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.mode_backup_detail)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.mode_two_way)).performClick()
        rule.runOnIdle {
            assertEquals(listOf(SyncMode.TWO_WAY), chosen)
            mode = SyncMode.TWO_WAY
        }
        rule.onNodeWithText(text(R.string.mode_two_way_detail)).assertIsDisplayed()
    }

    @Test
    fun theFirstSyncShowsWhatEachEmulatorDoes() {
        fun running(
            name: String,
            step: SyncStep?,
        ) = EmulatorProgress(name, SyncPhase.RUNNING, step)
        var sync by mutableStateOf(
            FirstSync(
                emulators = 8,
                synced = 1,
                progress =
                    listOf(
                        running("Azahar", null),
                        running("RetroArch", SyncStep.Finding(120, 900)),
                        running("Dolphin", SyncStep.InRomm(3, 28)),
                        running("NetherSX2", SyncStep.Reading("Quest.iso")),
                        running("Eden", SyncStep.Sending(3, 12)),
                        EmulatorProgress("Cemu", SyncPhase.WAITING),
                        EmulatorProgress("PPSSPP", SyncPhase.LATER),
                        EmulatorProgress("Asterwake", SyncPhase.PROBLEM),
                        EmulatorProgress("DuckStation", SyncPhase.DONE),
                    ),
            ),
        )
        rule.setContent {
            SaveHallaTheme {
                SetupFlow(state(SetupStep.FIRST_SYNC).copy(firstSync = sync), SetupActions(), null, EmulatorsActions())
            }
        }

        fun shows(
            emulator: String,
            text: String,
        ) = rule.onNode(hasText(emulator) and hasText(text)).performScrollTo().assertIsDisplayed()
        shows("Azahar", text(R.string.first_sync_settings))
        shows("RetroArch", "Finding the game of each save: 120 of 900 files")
        shows("Dolphin", text(R.string.first_sync_in_romm, 3, 28))
        shows("NetherSX2", text(R.string.first_sync_reading, "Quest.iso"))
        shows("Eden", text(R.string.first_sync_sending, 3, 12))
        shows("Cemu", text(R.string.first_sync_waiting))
        shows("PPSSPP", text(R.string.first_sync_later))
        shows("Asterwake", text(R.string.first_sync_problem))
        shows("DuckStation", text(R.string.first_sync_done))
        rule.runOnIdle { sync = sync.copy(scan = ScanProgress(1, 2, reading = true)) }
        shows("Azahar", text(R.string.first_sync_scan))
    }

    @Test
    fun theFirstSyncShowsHowFarRommsListIs() {
        val azahar = EmulatorProgress("Azahar", SyncPhase.RUNNING)
        var sync by mutableStateOf(
            FirstSync(listing = CatalogProgress(500, 18_027), emulators = 1, progress = listOf(azahar)),
        )
        rule.setContent {
            SaveHallaTheme {
                SetupFlow(state(SetupStep.FIRST_SYNC).copy(firstSync = sync), SetupActions(), null, EmulatorsActions())
            }
        }
        val listed = "Read 500 of 18027 games in RomM's list"
        rule.onNodeWithText(listed).performScrollTo().assertIsDisplayed()
        rule
            .onNode(
                hasText("Azahar") and hasText(text(R.string.first_sync_listing)),
            ).performScrollTo()
            .assertIsDisplayed()
        // The scan of the folders runs beside it.
        rule.runOnIdle { sync = sync.copy(scan = ScanProgress(1, 2, reading = true)) }
        rule.onNodeWithText(listed).performScrollTo().assertIsDisplayed()
        rule.onNode(hasText("Azahar") and hasText(text(R.string.first_sync_scan))).performScrollTo().assertIsDisplayed()
        // An older RomM doesn't say how many games it has.
        rule.runOnIdle { sync = sync.copy(scan = null, listing = CatalogProgress(0, 0)) }
        rule.onNodeWithText(listed).assertDoesNotExist()
    }
}
