package io.github.theprismsystem.savehalla.launch

import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.Ack
import io.github.theprismsystem.savehalla.core.helper.AllowOverlay
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.Hello
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.helper.HelperProtocol
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.RemoveFile
import io.github.theprismsystem.savehalla.core.helper.Stat
import io.github.theprismsystem.savehalla.core.helper.StatResult
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.helper.HelperClient
import io.github.theprismsystem.savehalla.ui.launch.LaunchGameUi
import io.github.theprismsystem.savehalla.ui.launch.LaunchUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Needs the helper running as root and the stand-in emulator installed. scripts/device-test.sh does both. */
@RunWith(AndroidJUnit4::class)
class LaunchPopupDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.cacheDir, "launch-test")
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private lateinit var session: HelperSession
    private lateinit var popup: LaunchPopup

    private val path = "/g/gshe.iso"
    private val key = ConflictKey(GameKey(FAKE, path))
    private val target =
        GameTarget(
            LocalGame(path, 10, 1, "gamecube", GameIdentity("gamecube", "47534845", "GSHE", "GSHE", 0), null),
            7,
            path,
        )
    private val remote =
        RommSave(70, "save.zip", "autosave", "2026-12-23T10:00:00", "theirs", 7, "dolphin_standalone", "dev-2")
    private val offer = LaunchDecision.Offer(listOf(LaunchOffer(target, remote, false)))
    private val shown = LaunchUi(listOf(LaunchGameUi("SaveHalla Disc", 1_000L, 2_000L, false)))
    private val pulled = mutableListOf<LaunchOffer>()

    @Before
    fun connect() =
        runBlocking {
            dir.deleteRecursively()
            session = requireNotNull(HelperClient(context).connect(scope)) { "No helper; run scripts/device-test.sh" }
            val hello = session.call { Hello(it, HelperProtocol.VERSION, 1, listOf(context.packageName, FAKE)) }.first
            assertIs<HelloOk>(hello)
            assertIs<Ok>(session.call { AllowOverlay(it) }.first)
            withTimeout(TIMEOUT_MS) { while (!Settings.canDrawOverlays(context)) delay(POLL_MS) }
            shell("am force-stop $FAKE")
            session.call { RemoveFile(it, SAVE) }
            assertIs<Ok>(session.call { Watch(it, listOf(FAKE), hold = listOf(FAKE)) }.first)
            popup = LaunchPopup(context)
        }

    @After
    fun close() =
        runBlocking {
            session.call { Watch(it, listOf(FAKE)) }
            session.close()
            scope.cancel()
            shell("am force-stop $FAKE")
            dir.deleteRecursively()
            Unit
        }

    @Test
    fun popupTakesGamepadInputOverAHeldEmulator() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val asking = ask(heldStandIn())
                press("KEYCODE_BUTTON_A")
                asking.await()
                assertEquals(offer.games, pulled)
                assertFalse(popup.isShowing)
                while (saveSize() == null) delay(POLL_MS)
            }
        }

    @Test
    fun aPressMeantForTheEmulatorIsNoAnswer() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val held = heldStandIn()
                val asking = async { LaunchPrompt(popup, records).ask(held, offer, shown) { PullOutcome.Pulled } }
                while (!popup.isShowing) delay(POLL_MS)
                popup.answerNow(Choice.KEEP_ROMM)
                assertFalse(asking.isCompleted)
                while (!popup.focused) delay(POLL_MS)
                popup.answerNow(Choice.KEEP_ROMM)
                assertFalse(asking.isCompleted)
                delay(LaunchPopup.SETTLE_MS)
                press("KEYCODE_BUTTON_B")
                assertEquals(emptyList(), asking.await())
            }
        }

    @Test
    fun bSkipsASaveThatChangedOnlyInRomm() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val asking = ask(heldStandIn())
                press("KEYCODE_BUTTON_B")
                asking.await()
                assertEquals(emptyList(), pulled)
                // The device's older save must not go up over RomM's.
                assertEquals(emptyMap(), records.read().answers)
                assertNull(records.read().conflicts[key])
                while (saveSize() == null) delay(POLL_MS)
            }
        }

    /** The player went to "Not now" with the D-pad, so A takes that and not RomM's save. */
    @Test
    fun aGivesTheAnswerThatHasTheFocus() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val asking = ask(heldStandIn())
                // The first only ends Android's touch mode. On a narrow screen the answers are under each other.
                listOf("RIGHT", "RIGHT", "DOWN", "DOWN").forEach { press("KEYCODE_DPAD_$it") }
                press("KEYCODE_BUTTON_A")
                assertEquals(emptyList(), asking.await())
                assertEquals(emptyList(), pulled)
                while (saveSize() == null) delay(POLL_MS)
            }
        }

    @Test
    fun helperReleaseClosesThePopup() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                // Unacknowledged, the helper lets the stand-in run after its answer window.
                ask(heldStandIn(ack = false)).await()
                assertFalse(popup.isShowing)
                assertEquals(emptyList(), pulled)
                assertEquals(70, records.read().conflicts[key]?.remoteId)
                assertNull(records.read().answers[key])
            }
        }

    @Test
    fun unansweredPopupLeavesAConflictAndLetsTheGameRun() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                // Acknowledged, so the helper would hold it for a minute: only the popup's own window ends it.
                ask(heldStandIn(), ANSWER_MS).await()
                assertFalse(popup.isShowing)
                assertEquals(emptyList(), pulled)
                assertEquals(70, records.read().conflicts[key]?.remoteId)
                while (saveSize() == null) delay(POLL_MS)
            }
        }

    @Test
    fun failedPullIsRecordedAsAConflict() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val asking = ask(heldStandIn(), outcome = PullOutcome.SignedOut)
                press("KEYCODE_BUTTON_A")
                // Told back to the guard, which marks the account signed out and tells the player.
                assertEquals(offer.games.map { it to PullOutcome.SignedOut }, asking.await())
                assertEquals(70, records.read().conflicts[key]?.remoteId)
                while (saveSize() == null) delay(POLL_MS)
            }
        }

    @Test
    fun errorWhileHeldStillResumes() =
        runBlocking {
            withTimeout(TIMEOUT_MS) {
                val held = heldStandIn()
                val prompt = LaunchPrompt(popup, records)
                // On the test's supervisor scope, so the failure reaches the assertion, not the test runner.
                val asking =
                    scope.async {
                        prompt.ask(
                            held,
                            offer,
                            shown,
                        ) { throw IOException("the helper went away") }
                    }
                while (!popup.focused && !asking.isCompleted) delay(POLL_MS)
                delay(LaunchPopup.SETTLE_MS)
                press("KEYCODE_BUTTON_A")
                assertIs<IOException>(runCatching { asking.await() }.exceptionOrNull())
                assertFalse(popup.isShowing)
                while (saveSize() == null) delay(POLL_MS)
            }
        }

    private suspend fun CoroutineScope.heldStandIn(ack: Boolean = true): Held {
        val held = next(EventType.HELD)
        shell("am start -n $FAKE/.WriteSavesActivity")
        val event = held.await()
        if (ack) assertIs<Ok>(session.call { Ack(it, FAKE, event.pid) }.first)
        return Held(session, event)
    }

    private suspend fun CoroutineScope.ask(
        held: Held,
        answerMs: Long = LaunchPrompt.ANSWER_MS,
        outcome: PullOutcome = PullOutcome.Pulled,
    ): Deferred<List<Pair<LaunchOffer, PullOutcome>>> {
        val prompt = LaunchPrompt(popup, records, answerMs)
        val asking =
            async {
                prompt.ask(held, offer, shown) {
                    pulled += it
                    outcome
                }
            }
        while (!popup.focused && !asking.isCompleted) delay(POLL_MS)
        // The popup takes no answer right after it appears.
        delay(LaunchPopup.SETTLE_MS)
        return asking
    }

    /** Sends [key] as the gamepad does, to the window that has focus. */
    private fun press(key: String) = shell("input gamepad keyevent $key")

    private fun CoroutineScope.next(type: EventType): Deferred<HelperEvent> =
        async(start = CoroutineStart.UNDISPATCHED) { session.events.first { it.pkg == FAKE && it.type == type } }

    private suspend fun saveSize(): Long? = (session.call { Stat(it, SAVE) }.first as? StatResult)?.entry?.size

    private fun shell(command: String): String {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString() }
    }

    private companion object {
        const val FAKE = "io.github.theprismsystem.savehalla.fakeemulator"
        const val SAVE = "/storage/emulated/0/Android/data/$FAKE/files/GC/USA/Card A/01-GSHE-SaveHalla.gci"
        const val TIMEOUT_MS = 30_000L
        const val ANSWER_MS = 2_000L
        const val POLL_MS = 100L

        init {
            check(BuildConfig.DEBUG) { "Device tests run against the debug build" }
        }
    }
}
