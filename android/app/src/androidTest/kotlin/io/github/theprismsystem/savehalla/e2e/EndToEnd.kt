package io.github.theprismsystem.savehalla.e2e

import android.app.Application
import android.net.ConnectivityManager
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.WindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToLog
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.data.DataChoice
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.match.CatalogCache
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.status.WaitingUploads
import io.github.theprismsystem.savehalla.core.sync.RefreshTimes
import io.github.theprismsystem.savehalla.core.upload.UploadRecords
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.ui.setup.APPROVAL_LINK_TAG
import io.github.theprismsystem.savehalla.ui.status.SUMMARY_TAG
import io.github.theprismsystem.savehalla.work.ShareSavesWorker
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.UploadGamesWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import java.io.File
import java.util.UUID
import kotlin.test.assertContentEquals

internal const val DISC = "SaveHalla Disc (USA).iso"

/** The test server's second disc, named like [DISC]. scripts/romm-test-server.sh makes it. */
internal const val REV_1 = "SaveHalla Disc (USA) (Rev 1).iso"
internal const val GAME = "SaveHalla Disc"
internal const val STAND_IN_PACKAGE = "io.github.theprismsystem.savehalla.fakeemulator"

/** An app that every Android has and nothing opens, which stands in for a second emulator. */
internal const val SECOND_PACKAGE = "com.android.htmlviewer"

/** Longer than an emulator can still write its save after it closed. */
private const val SETTLED_MS = 8_000L

internal const val SECOND_FILES = "/storage/emulated/0/Android/data/$SECOND_PACKAGE/files"
internal const val STATE = "GSHE01.s01"
internal const val FILES = "/storage/emulated/0/Android/data/$STAND_IN_PACKAGE/files"
internal const val SAVE_NAME = "01-GSHE-SaveHalla.gci"
internal const val SAVE = "$FILES/GC/USA/Card A/$SAVE_NAME"
internal const val LOADED = "$FILES/loaded/$SAVE_NAME"
internal const val STATE_FILE = "$FILES/StateSaves/$STATE"

/** Where the stand-in moves its saves when started with its "moved" extra, outside its files folder. */
internal const val MOVED = "/storage/emulated/0/Android/data/$STAND_IN_PACKAGE/cache/moved"
internal const val UPLOAD_TIMEOUT_MS = 60_000L
private const val TIMEOUT_MS = 30_000L
private const val POLL_MS = 500L
private const val TAG = "SaveHallaEndToEnd"
private const val URL_ARG = "rommUrl"
private const val STAND_IN = "SaveHalla stand-in"
private const val POPUP = "SaveHalla launch popup"
private const val EMULATOR = "dolphin_standalone"
private const val GCI_ENTRY = 0x40
private const val GCI_BLOCK = 0x2000
private const val GCI_NAME_AT = 0x08
private const val GCI_BLOCKS_AT = 0x38
private const val VARIANT_AT = 0x6000

/** A card file's data, after the directory entry that sigil writes itself. */
internal fun data(gci: ByteArray): ByteArray = gci.copyOfRange(GCI_ENTRY, gci.size)

/** [disc] with [mark] written past its header: the same game, with a hash of its own. */
internal fun variant(
    disc: ByteArray,
    mark: String,
): ByteArray = disc.copyOf().also { mark.toByteArray().copyInto(it, VARIANT_AT) }

/**
 * First setup, the stand-in emulator and the RomM test server, for the end-to-end tests. They run
 * when scripts/device-test.sh passes the server (rommUrl, rommUser, rommPassword) and has started
 * the helper as root.
 */
class EndToEnd(
    private val rule: ComposeTestRule,
) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val args = InstrumentationRegistry.getArguments()
    val app = instrumentation.targetContext.applicationContext as Application
    val graph by lazy { SyncGraph.get(app) }
    val folder = File("/storage/emulated/0/SaveHallaEndToEnd")
    private var helperStartsBefore = emptySet<UUID>()

    /** The test library's disc, which the device tests carry as an asset. */
    val disc: ByteArray get() =
        instrumentation.context.assets
            .open(DISC)
            .use { it.readBytes() }

    fun text(id: Int): String = app.getString(id)

    fun shell(command: String): String =
        ParcelFileDescriptor
            .AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    val metered: Boolean get() =
        checkNotNull(app.getSystemService(ConnectivityManager::class.java)).isActiveNetworkMetered

    /** Turns Wi-Fi off and on again when the emulator isn't on it. */
    fun useWifi() {
        if (!metered) return
        shell("svc wifi disable")
        shell("svc wifi enable")
        await("Wi-Fi") { !metered }
    }

    fun exists(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    fun click(matcher: SemanticsMatcher) {
        val scrolls = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)
        if (exists(matcher and hasAnyAncestor(scrolls))) rule.onNode(matcher).performScrollTo()
        rule.onNode(matcher).performClick()
    }

    /** Waits until [condition] holds. When it never does, [state] is part of the error. */
    fun await(
        what: String,
        timeoutMs: Long = TIMEOUT_MS,
        state: () -> String = { "" },
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() >= deadline) {
                // What was on screen, in logcat under this tag, for working out why.
                runCatching { rule.onAllNodes(isRoot()).printToLog(TAG, maxDepth = Int.MAX_VALUE) }
                error("timed out waiting for $what ${state()}".trim())
            }
            Thread.sleep(POLL_MS)
        }
    }

    /** The syncs and the copies between emulators that WorkManager has, ended ones too. */
    private fun works(): List<WorkInfo> =
        listOf(SyncEmulatorWorker::class, ShareSavesWorker::class)
            .flatMap { WorkManager.getInstance(app).getWorkInfosByTag(it.java.name).get() }

    /** What SaveHalla knows of the saves and has still to do, for a failure's message. */
    fun known(): String {
        val records = graph.records.read()
        val open = works().filterNot { it.state.isFinished }.map { "${it.state} (attempt ${it.runAttemptCount})" }
        return "conflicts=${records.conflicts} answers=${records.answers} games=${records.games} " +
            "shared=${graph.shared.read()} work=$open"
    }

    /**
     * Waits until no sync and no copy between the emulators runs or is to run. What a test waits for, such as a save in
     * RomM, can be there before the sync that made it ends, and can come from an earlier sync than the test means.
     */
    fun awaitWork() = await("the syncs and copies", UPLOAD_TIMEOUT_MS, ::known) { works().all { it.state.isFinished } }

    fun showing(id: Int) = await(text(id)) { exists(hasText(text(id))) }

    /** The test server's admin. The test is skipped when the device script passed no server. */
    fun admin(): RommAdmin {
        val server = args.getString(URL_ARG)
        val user = args.getString("rommUser")
        val password = args.getString("rommPassword")
        assumeTrue("the device script passes the RomM test server", server != null && user != null && password != null)
        return RommAdmin(checkNotNull(server), checkNotNull(user), checkNotNull(password))
    }

    fun cleanUp() {
        if (args.getString(URL_ARG) != null) reset()
    }

    /**
     * Enters the server's address from a fresh install, with [disc] in the games folder and no
     * saves of the test discs in RomM. Returns the code that RomM is to approve or deny.
     */
    fun startSetup(
        romm: RommAdmin,
        disc: ByteArray = this.disc,
        uploadGames: Boolean = false,
    ): String {
        listOf(DISC, REV_1).forEach { romm.clear(romm.romId(it)) }
        reset()
        graph.settings.update { it.copy(uploadGames = uploadGames) }
        shell("appops set ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        folder.mkdirs()
        File(folder, DISC).writeBytes(disc)
        val keepPrivate = hasText(text(R.string.action_keep_private)) and hasClickAction()
        await("the choice of a data folder") { exists(keepPrivate) }
        click(keepPrivate)
        await("the address field") { exists(hasSetTextAction()) }
        rule.onNode(hasSetTextAction()).performTextInput(romm.server)
        click(hasText(text(R.string.action_continue)) and hasClickAction())
        await("the approval link") { exists(hasTestTag(APPROVAL_LINK_TAG)) }
        val link =
            rule
                .onNode(hasTestTag(APPROVAL_LINK_TAG))
                .fetchSemanticsNode()
                .config[SemanticsProperties.Text]
                .first()
                .text
        return checkNotNull(Regex("user_code=([A-Za-z0-9-]+)").find(link)).groupValues[1]
    }

    /** Signs in through setup, watches the stand-in, and starts in [mode]. */
    fun startSyncing(
        romm: RommAdmin,
        mode: SyncMode,
        disc: ByteArray = this.disc,
        uploadGames: Boolean = false,
    ) {
        romm.approve(startSetup(romm, disc, uploadGames), SignInScopes.of(uploadGames))

        // The helper the device script started is running, so setup goes on to the games.
        showing(R.string.setup_games_access)
        graph.settings.update { it.copy(gameFolders = listOf(folder.path)) }
        continueWhenReady()

        showing(R.string.setup_emulators_body)
        closeKeyboard()
        await(STAND_IN) { exists(hasText(STAND_IN)) }
        click(hasText(STAND_IN))
        continueWhenReady()

        showing(R.string.setup_start_body)
        if (mode == SyncMode.TWO_WAY) click(hasText(text(R.string.mode_two_way)) and hasClickAction())
        click(hasText(text(R.string.action_start_backing_up)) and hasClickAction())
        await("the status screen") { exists(hasTestTag(SUMMARY_TAG)) }
        await("the helper to get the watch list") { helperWatching() }
        assertEquals(mode, graph.settings.read().mode)
    }

    /** Starts the stand-in, which writes a new save and state and stays open. [moved] moves them to [MOVED]. */
    fun startStandIn(moved: Boolean = false) {
        shell("am start -n $STAND_IN_PACKAGE/.WriteSavesActivity --ez moved $moved --ez stay true")
    }

    /** Closes the stand-in as a player leaving it would, so SaveHalla syncs it. */
    fun closeStandIn() {
        shell("am force-stop $STAND_IN_PACKAGE")
    }

    /**
     * Starts the stand-in, which writes a new save and closes itself. Android can keep its process, which [isLeft]
     * tells. Waits until it can't be writing any more, and returns the save.
     */
    fun playAndLeave(): ByteArray {
        val before = read(SAVE)
        shell("am start -n $STAND_IN_PACKAGE/.WriteSavesActivity")
        await("the stand-in's new save") { read(SAVE)?.contentEquals(before) == false }
        val closedAt = System.currentTimeMillis()
        await("the stand-in to settle") { System.currentTimeMillis() - closedAt > SETTLED_MS }
        return checkNotNull(read(SAVE))
    }

    /** Whether a process of the stand-in is there. A save must never be written beside one. */
    fun isLeft(): Boolean = shell("pidof $STAND_IN_PACKAGE").isNotBlank()

    /**
     * Starts the stand-in and waits for its new save and state, running [check] each time it looks.
     * Then runs [beforeClose], closes the stand-in and returns the save. With [moved], it saves in
     * [MOVED].
     */
    fun playOnce(
        moved: Boolean = false,
        check: () -> Unit = {},
        beforeClose: () -> Unit = {},
    ): ByteArray {
        val root = if (moved) MOVED else FILES
        val save = read(saveIn(root))
        val state = read(stateIn(root))
        startStandIn(moved)
        await("the stand-in's new save and state") {
            check()
            read(saveIn(root))?.contentEquals(save) == false && read(stateIn(root))?.contentEquals(state) == false
        }
        beforeClose()
        closeStandIn()
        return checkNotNull(read(saveIn(root)))
    }

    fun popupHasFocus(): Boolean = shell("dumpsys window").lines().any { "mCurrentFocus" in it && POPUP in it }

    /** A file under the stand-in's Android/data folder, read through the helper, or null when it isn't there. */
    fun read(
        path: String,
        pkg: String = STAND_IN_PACKAGE,
    ): ByteArray? =
        runBlocking {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            // The helper opens only the folders of the package a session names.
            val launched = graph.launcher(scope, pkg).ensureRunning(graph.settings.read().starter)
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
    fun gci(stamp: ByteArray): ByteArray {
        val bytes = ByteArray(GCI_ENTRY + GCI_BLOCK)
        "GSHE01".toByteArray().copyInto(bytes)
        "SaveHalla".toByteArray().copyInto(bytes, GCI_NAME_AT)
        bytes[GCI_BLOCKS_AT + 1] = 1
        stamp.copyInto(bytes, GCI_ENTRY)
        return bytes
    }

    /** RomM's saves of [romId] in the shared slot, from the stand-in's layout. */
    fun autosaves(
        romm: RommAdmin,
        romId: Int,
    ) = romm.saves(romId).filter { it.optString("slot") == "autosave" && it.optString("emulator") == EMULATOR }

    /** The copies SaveHalla kept of the stand-in's card file before pulls replaced it. */
    fun safetyCopies(): List<File> = File(app.filesDir, "safety").walkTopDown().filter { it.name == SAVE_NAME }.toList()

    /** The slot a backup of the stand-in's saves goes to. */
    fun slot(): String = graph.settings.read().let { it.uploadSlot(checkNotNull(it.deviceId), STAND_IN_PACKAGE) }

    /** Waits for RomM to hold one save of [romId] in [slot] and the stand-in's state. Returns both. */
    fun uploaded(
        romm: RommAdmin,
        romId: Int,
        slot: String,
    ): Pair<JSONObject, JSONObject> {
        var saves = emptyList<JSONObject>()
        var states = emptyList<JSONObject>()
        await("the save and state in RomM", UPLOAD_TIMEOUT_MS) {
            saves = romm.saves(romId).filter { it.optString("slot") == slot && it.optString("emulator") == EMULATOR }
            states = romm.states(romId).filter { it.optString("file_name") == STATE }
            saves.isNotEmpty() && states.isNotEmpty()
        }
        assertEquals(1, saves.size)
        assertEquals(1, states.size)
        return saves.single() to states.single()
    }

    /** RomM's [save] and [state] hold the bytes the stand-in wrote under [root]. */
    fun assertRommHolds(
        romm: RommAdmin,
        save: JSONObject,
        state: JSONObject,
        root: String = FILES,
    ) {
        assertContentEquals(read(saveIn(root))?.let(::data), data(romm.content(save.getInt("id"))))
        assertContentEquals(read(stateIn(root)), romm.stateContent(state.getInt("id")))
    }

    private fun saveIn(root: String) = "$root/GC/USA/Card A/$SAVE_NAME"

    private fun stateIn(root: String) = "$root/StateSaves/$STATE"

    /**
     * The tests type faster than the keyboard opens. It then stays open after its field is gone, and covers half of
     * a small screen.
     */
    private fun closeKeyboard() {
        await("the keyboard to close") {
            instrumentation.runOnMainSync {
                ActivityLifecycleMonitorRegistry
                    .getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .forEach { it.window.insetsController?.hide(WindowInsets.Type.ime()) }
            }
            "mInputShown=true" !in shell("dumpsys input_method")
        }
        rule.waitForIdle()
    }

    private fun continueWhenReady() {
        val button = hasText(text(R.string.action_continue)) and hasClickAction() and isEnabled()
        await("Continue to be enabled") { exists(button) }
        click(button)
    }

    private fun reset() {
        // A sync left retrying by one test would otherwise run inside the next. Other tests' work,
        // such as the wake test's, stays.
        val work = WorkManager.getInstance(app)
        val syncs = SyncEmulatorWorker.tag(STAND_IN_PACKAGE)
        work.cancelAllWorkByTag(syncs).result.get()
        UploadGamesWorker.cancel(app)
        // A cancelled run that's mid-upload can still write its records, so let it end first.
        await("the stand-in's sync to stop") {
            work.getWorkInfosByTag(syncs).get().none { it.state == WorkInfo.State.RUNNING }
        }
        helperStartsBefore =
            work
                .getWorkInfosForUniqueWork(StartHelperWorker.NAME)
                .get()
                .map { it.id }
                .toSet()
        SyncStatusService.stop(app)
        graph.account.signOut()
        graph.settings.write(Settings())
        graph.dataChoice.write(DataChoice())
        graph.records.write(SyncRecords())
        graph.library.write(LibraryIndex(emptyList()))
        graph.answers.write(MatchAnswers())
        graph.times.write(RefreshTimes())
        graph.catalog.write(CatalogCache())
        graph.pending.write(PendingAnswers())
        graph.waiting.write(WaitingUploads())
        graph.uploads.write(UploadRecords())
        graph.shared.write(ShareRecords())
        shell("rm -rf ${SECOND_FILES.removeSuffix("/files")}")
        folder.deleteRecursively()
        File(app.filesDir, "safety").deleteRecursively()
        // Its settings too, which a test may have pointed at another save folder.
        shell("pm clear $STAND_IN_PACKAGE")
        shell("rm -rf /storage/emulated/0/Android/data/$STAND_IN_PACKAGE")
    }

    private fun helperWatching(): Boolean {
        val work = WorkManager.getInstance(app).getWorkInfosForUniqueWork(StartHelperWorker.NAME).get()
        Log.d(TAG, "start-helper work: ${work.map { it.state }}")
        // One from before this test's reset doesn't count.
        return work.any { it.state == WorkInfo.State.SUCCEEDED && it.id !in helperStartsBefore }
    }
}
