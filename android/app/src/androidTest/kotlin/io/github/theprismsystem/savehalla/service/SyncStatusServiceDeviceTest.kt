package io.github.theprismsystem.savehalla.service

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Needs the helper scripts/device-test.sh starts as root, and the stand-in emulator it installs. */
@RunWith(AndroidJUnit4::class)
class SyncStatusServiceDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val graph = SyncGraph.get(context)
    private lateinit var before: Settings

    private fun shell(command: String): String =
        ParcelFileDescriptor
            .AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    private fun uploads() =
        WorkManager
            .getInstance(context)
            .getWorkInfosByTag(SyncEmulatorWorker.tag(STAND_IN))
            .get()
            .map { it.id }
            .toSet()

    private fun await(
        what: String,
        condition: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting for $what" }
            Thread.sleep(POLL_MS)
        }
    }

    @Before
    fun watchTheStandIn() {
        assumeTrue("run through scripts/device-test.sh", shell("pidof savehalla-helper").isNotBlank())
        before = graph.settings.read()
        graph.settings.write(
            Settings(
                serverUrl = "https://romm.example",
                deviceId = "service-test",
                backupStarted = true,
                notification = NotificationMode.ALWAYS,
                watched = setOf(STAND_IN),
            ),
        )
    }

    @After
    fun restore() {
        SyncStatusService.stop(context)
        shell("am force-stop $STAND_IN")
        graph.settings.write(before)
    }

    @Test
    fun closeWakesTheAppOnceTheServiceStops() {
        SyncStatusService.startIfWanted(context)
        // The service hears the stand-in start only once the helper has its watch list, so start it until it does.
        await("the service to see the stand-in") {
            shell("am force-stop $STAND_IN")
            shell("am start -W -n $STAND_IN/.WriteSavesActivity")
            Thread.sleep(SEEN_MS)
            STAND_IN in RunningEmulators.packages
        }

        SyncStatusService.stop(context)
        await("the service to stop") { RunningEmulators.packages.isEmpty() }
        val queued = uploads()
        shell("am force-stop $STAND_IN")

        // With the service gone, only the helper waking the app queues this upload.
        await("an upload queued by the helper's wake") { (uploads() - queued).isNotEmpty() }
    }

    private companion object {
        const val STAND_IN = "io.github.theprismsystem.savehalla.fakeemulator"
        const val TIMEOUT_MS = 20_000L
        const val POLL_MS = 250L
        const val SEEN_MS = 1_000L
    }
}
