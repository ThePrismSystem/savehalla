package io.github.theprismsystem.savehalla.e2e

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.status.WaitingUploads
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.ui.setup.APPROVAL_LINK_TAG
import io.github.theprismsystem.savehalla.ui.status.SUMMARY_TAG
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertContentEquals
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
        SyncStatusService.stop(app)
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
        File(app.filesDir, "safety").deleteRecursively()
        shell("am force-stop $STAND_IN_PACKAGE")
        shell("rm -rf /storage/emulated/0/Android/data/$STAND_IN_PACKAGE/files")
    }

    @After
    fun cleanUp() {
        if (args.getString(URL_ARG) != null) reset()
    }

    /** Signs in through setup, watches the stand-in, and starts in [mode]; returns the RomM admin. */
    private fun startSyncing(mode: SyncMode): RommAdmin {
        val server = args.getString(URL_ARG)
        val user = args.getString("rommUser")
        val password = args.getString("rommPassword")
        assumeTrue("the device script passes the RomM test server", server != null && user != null && password != null)
        val romm = RommAdmin(server!!, user!!, password!!)
        romm.clear(romm.romId(DISC))
        reset()
        shell("appops set ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        folder.mkdirs()
        instrumentation.context.assets.open(DISC).use { input ->
            File(folder, DISC).outputStream().use { input.copyTo(it) }
        }
        await("the address field") { exists(hasSetTextAction()) }
        rule.onNode(hasSetTextAction()).performTextInput(server)
        rule.onNode(hasText(text(R.string.action_continue)) and hasClickAction()).performClick()
        await("the approval link") { exists(hasTestTag(APPROVAL_LINK_TAG)) }
        val link =
            rule
                .onNode(hasTestTag(APPROVAL_LINK_TAG))
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .first()
                .text
        val code = checkNotNull(Regex("user_code=([A-Za-z0-9-]+)").find(link)).groupValues[1]
        romm.approve(code, SignInScopes.of(uploadGames = false))

        // The helper the device script started is running, so setup goes on to the games.
        showing(R.string.setup_games_access)
        graph.settings.update { it.copy(gameFolders = listOf(folder.path)) }
        continueWhenReady()

        showing(R.string.setup_emulators_body)
        await(STAND_IN) { exists(hasText(STAND_IN)) }
        rule.onNode(hasText(STAND_IN)).performClick()
        continueWhenReady()

        showing(R.string.setup_start_body)
        if (mode ==
            SyncMode.TWO_WAY
        ) {
            rule.onNode(hasText(text(R.string.mode_two_way)) and hasClickAction()).performClick()
        }
        rule.onNode(hasText(text(R.string.action_start_backing_up)) and hasClickAction()).performClick()
        await("the status screen") { exists(hasTestTag(SUMMARY_TAG)) }
        await("the helper to get the watch list") { helperWatching() }
        assertEquals(mode, graph.settings.read().mode)
        return romm
    }

    @Test
    fun closedEmulatorsSavesReachRomm() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = startSyncing(SyncMode.BACKUP_ONLY)
            shell("am start -W -n $STAND_IN_PACKAGE/.WriteSavesActivity")
            await("the stand-in's save state") {
                shell("ls /storage/emulated/0/Android/data/$STAND_IN_PACKAGE/files/StateSaves").contains(STATE)
            }
            shell("am force-stop $STAND_IN_PACKAGE")

            val slot = graph.settings.read().let { it.uploadSlot(checkNotNull(it.deviceId)) }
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

    @Test
    fun twoWayOffersRommsNewerSaveAtLaunch() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = startSyncing(SyncMode.TWO_WAY)
            val romId = romm.romId(DISC)

            // The first start finds nothing newer in RomM, and closing it uploads to the shared slot.
            shell("am start -n $STAND_IN_PACKAGE/.WriteSavesActivity")
            await("the stand-in's save") { read(SAVE) != null }
            shell("am force-stop $STAND_IN_PACKAGE")
            await("the save in RomM's shared slot", UPLOAD_TIMEOUT_MS) { autosaves(romm, romId).isNotEmpty() }
            val before = checkNotNull(read(SAVE))

            // Another device saves later.
            val newer = gci("newer, from Odin".toByteArray())
            val odin = romm.registerDevice("Odin")
            val newerId = romm.uploadSave(romId, "autosave", odin, SAVE.substringAfterLast('/') to newer, "e2e-newer")

            shell("am start -n $STAND_IN_PACKAGE/.WriteSavesActivity")
            await("the launch popup to have focus") {
                shell("dumpsys window").lines().any {
                    "mCurrentFocus" in it &&
                        POPUP in it
                }
            }
            shell("input gamepad keyevent KEYCODE_BUTTON_A")
            await("the stand-in to load its save") { read(LOADED) != null }
            // Sigil writes the card's directory entry itself, so the save's data is what must match.
            assertContentEquals(
                newer.copyOfRange(GCI_ENTRY, newer.size),
                read(LOADED)?.let { it.copyOfRange(GCI_ENTRY, it.size) },
            )
            val kept =
                File(
                    app.filesDir,
                    "safety",
                ).walkTopDown().filter { it.name == SAVE.substringAfterLast('/') }.toList()
            assertEquals(listOf(before.toList()), kept.map { it.readBytes().toList() })

            // The stand-in writes over RomM's save as it runs; closing it sends that to the shared slot.
            await("the stand-in's own save") {
                read(
                    SAVE,
                )?.let { !it.copyOfRange(GCI_ENTRY, it.size).contentEquals(newer.copyOfRange(GCI_ENTRY, newer.size)) }
                    ?: false
            }
            shell("am force-stop $STAND_IN_PACKAGE")
            await("the stand-in's change in RomM", UPLOAD_TIMEOUT_MS) {
                autosaves(romm, romId).any {
                    it.getInt("id") >
                        newerId
                }
            }
            assertEquals(emptyMap(), graph.records.read().conflicts)
        }
    }

    @Test
    fun restoringAnOlderVersionSendsItToRomm() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = startSyncing(SyncMode.BACKUP_ONLY)
            val romId = romm.romId(DISC)
            val slot = graph.settings.read().let { it.uploadSlot(checkNotNull(it.deviceId)) }
            val inSlot = { romm.saves(romId).filter { it.optString("slot") == slot } }

            shell("am start -W -n $STAND_IN_PACKAGE/.WriteSavesActivity")
            await("the stand-in's first save") { read(SAVE) != null }
            shell("am force-stop $STAND_IN_PACKAGE")
            await("the first save in RomM", UPLOAD_TIMEOUT_MS) { inSlot().size == 1 }
            val first = checkNotNull(read(SAVE))

            shell("am start -W -n $STAND_IN_PACKAGE/.WriteSavesActivity")
            await("the stand-in's second save") { read(SAVE)?.contentEquals(first) == false }
            shell("am force-stop $STAND_IN_PACKAGE")
            await("the second save in RomM", UPLOAD_TIMEOUT_MS) { inSlot().size == 2 }

            rule.onNode(hasText(text(R.string.nav_games)) and hasClickAction()).performClick()
            val game = hasText(GAME, substring = true) and hasClickAction()
            await("the game in the list") { exists(game) }
            rule.onNode(game).performClick()
            val restore = hasText(text(R.string.versions_restore)) and hasClickAction()
            await("both versions") { rule.onAllNodes(restore).fetchSemanticsNodes().size == 2 }
            // Newest first, so the older version is the second.
            rule.onAllNodes(restore)[1].performClick()
            rule.onNode(hasText(text(R.string.versions_restore)) and hasAnyAncestor(isDialog())).performClick()
            showing(R.string.versions_restored)
            assertContentEquals(
                first.copyOfRange(GCI_ENTRY, first.size),
                read(SAVE)?.let { it.copyOfRange(GCI_ENTRY, it.size) },
            )

            // Sigil writes the card's directory entry itself, so RomM keeps the restored save as a
            // third version, whose data is the first one's.
            await("the restored version as RomM's newest", UPLOAD_TIMEOUT_MS) {
                val newest = inSlot().maxWith(compareBy({ it.getString("updated_at") }, { it.getInt("id") }))
                val data = romm.content(newest.getInt("id"))
                data.copyOfRange(GCI_ENTRY, data.size).contentEquals(first.copyOfRange(GCI_ENTRY, first.size))
            }
        }
    }

    private fun autosaves(
        romm: RommAdmin,
        romId: Int,
    ) = romm.saves(romId).filter { it.optString("slot") == "autosave" && it.optString("emulator") == EMULATOR }

    /** A file under the stand-in's Android/data folder, read through the helper, or null when it isn't there. */
    private fun read(path: String): ByteArray? =
        runBlocking {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            // Through the launcher, whose hello tells the helper the watched emulators' folders.
            val launched = graph.launcher(scope).ensureRunning(graph.settings.read().starter)
            val session = checkNotNull((launched as? LaunchResult.Running)?.session) { "the helper isn't running" }
            try {
                val into = File(app.cacheDir, "e2e-read")
                runCatching { HelperRootAccess(session).copy(path, into) }.map { into.readBytes() }.getOrNull()
            } finally {
                session.close()
                scope.cancel()
            }
        }

    /** The stand-in's one-block GCI for GSHE01 with [stamp] at the start of the block. */
    private fun gci(stamp: ByteArray): ByteArray {
        val bytes = ByteArray(GCI_ENTRY + GCI_BLOCK)
        "GSHE01".toByteArray().copyInto(bytes)
        "SaveHalla".toByteArray().copyInto(bytes, GCI_NAME_AT)
        bytes[GCI_BLOCKS_AT + 1] = 1
        stamp.copyInto(bytes, GCI_ENTRY)
        return bytes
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
        const val GAME = "SaveHalla Disc"
        const val STAND_IN = "SaveHalla stand-in"
        const val STAND_IN_PACKAGE = "io.github.theprismsystem.savehalla.fakeemulator"
        const val STATE = "GSHE01.s01"
        const val FILES = "/storage/emulated/0/Android/data/$STAND_IN_PACKAGE/files"
        const val SAVE = "$FILES/GC/USA/Card A/01-GSHE-SaveHalla.gci"
        const val LOADED = "$FILES/loaded/01-GSHE-SaveHalla.gci"
        const val POPUP = "SaveHalla launch popup"
        const val GCI_ENTRY = 0x40
        const val GCI_BLOCK = 0x2000
        const val GCI_NAME_AT = 0x08
        const val GCI_BLOCKS_AT = 0x38
        const val EMULATOR = "dolphin_standalone"
        const val TIMEOUT_MS = 30_000L
        const val UPLOAD_TIMEOUT_MS = 60_000L
        const val POLL_MS = 500L
    }
}
