package io.github.theprismsystem.savehalla.e2e

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToLog
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.status.WaitingUploads
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.ui.setup.USER_CODE_TAG
import io.github.theprismsystem.savehalla.ui.status.SUMMARY_TAG
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals

/**
 * First setup against the RomM test server, then a save and a save state from the stand-in
 * emulator reaching RomM when it closes. Runs when scripts/device-test.sh passes the server
 * (rommUrl, rommUser, rommPassword) and has started the helper as root.
 */
@RunWith(AndroidJUnit4::class)
class EndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext
    private val args = InstrumentationRegistry.getArguments()
    private val graph by lazy { SyncGraph.get(app) }
    private val folder = File("/storage/emulated/0/SaveHallaEndToEnd")

    private fun text(id: Int) = app.getString(id)

    private fun shell(command: String): String =
        ParcelFileDescriptor
            .AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(command),
            ).bufferedReader()
            .use {
                it.readText()
            }

    private fun exists(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun await(
        what: String,
        timeoutMs: Long = TIMEOUT_MS,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                // What was on screen, in logcat under this tag, for working out why.
                runCatching { rule.onAllNodes(isRoot()).printToLog(TAG, maxDepth = Int.MAX_VALUE) }
                error("timed out waiting for $what")
            }
            Thread.sleep(POLL_MS)
        }
    }

    private fun showing(id: Int) = await(text(id)) { exists(hasText(text(id))) }

    private fun continueWhenReady() {
        val button = hasText(text(R.string.action_continue)) and hasClickAction() and isEnabled()
        await("Continue to be enabled") { exists(button) }
        rule.onNode(button).performClick()
    }

    private fun reset() {
        graph.account.signOut()
        graph.settings.write(Settings())
        graph.records.write(SyncRecords())
        graph.library.write(LibraryIndex(emptyList()))
        graph.answers.write(MatchAnswers())
        graph.times.write(RefreshTimes())
        graph.catalog.write(CatalogCache())
        graph.pending.write(PendingAnswers())
        graph.waiting.write(WaitingUploads())
        folder.deleteRecursively()
        shell("am force-stop $STAND_IN_PACKAGE")
        shell("rm -rf /storage/emulated/0/Android/data/$STAND_IN_PACKAGE/files")
    }

    @After
    fun cleanUp() {
        if (args.getString(URL_ARG) != null) reset()
    }

    @Test
    fun closedEmulatorsSavesReachRomm() {
        val server = args.getString(URL_ARG)
        val user = args.getString("rommUser")
        val password = args.getString("rommPassword")
        assumeTrue("the device script passes the RomM test server", server != null && user != null && password != null)
        val romm = RommAdmin(server!!, user!!, password!!)
        reset()
        shell("appops set ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        folder.mkdirs()
        instrumentation.context.assets.open(DISC).use { input ->
            File(folder, DISC).outputStream().use { input.copyTo(it) }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            await("the address field") { exists(hasSetTextAction()) }
            rule.onNode(hasSetTextAction()).performTextInput(server)
            rule.onNode(hasText(text(R.string.action_continue)) and hasClickAction()).performClick()
            await("the device code") { exists(hasTestTag(USER_CODE_TAG)) }
            val code =
                rule
                    .onNode(hasTestTag(USER_CODE_TAG))
                    .fetchSemanticsNode()
                    .config[SemanticsProperties.Text]
                    .first()
                    .text
            romm.approve(code, RommClient.SCOPES)

            // The helper the device script started is running, so setup goes on to the games.
            showing(R.string.setup_games_access)
            graph.settings.update { it.copy(gameFolders = listOf(folder.path)) }
            continueWhenReady()

            showing(R.string.setup_emulators_body)
            await(STAND_IN) { exists(hasText(STAND_IN)) }
            rule.onNode(hasText(STAND_IN)).performClick()
            continueWhenReady()

            showing(R.string.setup_start_body)
            rule.onNode(hasText(text(R.string.action_start_backing_up)) and hasClickAction()).performClick()
            await("the status screen") { exists(hasTestTag(SUMMARY_TAG)) }
            await("the helper to get the watch list") { helperWatching() }

            shell("am start -W -n $STAND_IN_PACKAGE/.WriteSavesActivity")
            await("the stand-in's save state") {
                shell("ls /storage/emulated/0/Android/data/$STAND_IN_PACKAGE/files/StateSaves").contains(STATE)
            }
            shell("am force-stop $STAND_IN_PACKAGE")

            val slot = graph.settings.read().deviceName
            val romId = romm.romId(DISC)
            var saves = emptyList<JSONObject>()
            var states = emptyList<JSONObject>()
            await("the save and state in RomM", UPLOAD_TIMEOUT_MS) {
                saves =
                    romm.saves(romId).filter { it.optString("slot") == slot && it.optString("emulator") == EMULATOR }
                states = romm.states(romId).filter { it.optString("file_name") == STATE }
                saves.isNotEmpty() && states.isNotEmpty()
            }
            assertEquals(1, saves.size)
            assertEquals(1, states.size)
            showing(R.string.status_all_in_romm)
        }
    }

    private fun helperWatching(): Boolean {
        val work = WorkManager.getInstance(app).getWorkInfosForUniqueWork(StartHelperWorker.NAME).get()
        Log.d(TAG, "start-helper work: ${work.map { it.state }}")
        return work.any { it.state == WorkInfo.State.SUCCEEDED }
    }

    private companion object {
        const val TAG = "SaveHallaEndToEnd"
        const val URL_ARG = "rommUrl"
        const val DISC = "SaveHalla Disc (USA).iso"
        const val STAND_IN = "SaveHalla stand-in"
        const val STAND_IN_PACKAGE = "io.github.theprismsystem.savehalla.fakeemulator"
        const val STATE = "GSHE01.s01"
        const val EMULATOR = "dolphin_standalone"
        const val TIMEOUT_MS = 30_000L
        const val UPLOAD_TIMEOUT_MS = 60_000L
        const val POLL_MS = 500L
    }
}
