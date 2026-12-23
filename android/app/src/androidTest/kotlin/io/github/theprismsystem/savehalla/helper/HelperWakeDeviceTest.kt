package io.github.theprismsystem.savehalla.helper

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.fail

/** Needs the helper scripts/device-test.sh starts as root, and the stand-in emulator it installs. */
@RunWith(AndroidJUnit4::class)
class HelperWakeDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun shell(command: String): String =
        ParcelFileDescriptor
            .AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(command),
            ).bufferedReader()
            .use {
                it.readText()
            }

    private fun uploads() = WorkManager.getInstance(context).getWorkInfosByTag(SyncEmulatorWorker.tag(STAND_IN)).get()

    /** What the helper and the event log saw, for a run where no upload was queued. */
    private fun whyNoUpload(): String {
        val uploads = uploads().map { "${it.id} ${it.state}" }
        val helperLog = shell("logcat -d -v time -s SaveHallaHelper").takeLast(LOG_CHARS)
        val events = shell("logcat -d -v time -b events").lines().filter { STAND_IN in it }.takeLast(LOG_LINES)
        return "the helper didn't wake the app for the closed stand-in\nuploads: $uploads\n" +
            "helper log:\n$helperLog\nstand-in events:\n${events.joinToString("\n")}"
    }

    @Test
    fun closeWakesTheAppWhileASessionWatchingSomethingElseIsOpen() =
        runBlocking {
            val launcher = SyncGraph.get(context).launcher(this)
            val watcher = launcher.ensureRunning(null) as? LaunchResult.Running
            assumeTrue("run through scripts/device-test.sh", watcher != null)
            watcher!!.session.call { Watch(it, listOf(STAND_IN)) }
            watcher.session.close()

            // A sync run reading another emulator's saves holds a session like this one.
            val busy = launcher.ensureRunning(null) as LaunchResult.Running
            try {
                val before = uploads().map { it.id }.toSet()
                shell("am start -W -n $STAND_IN/.WriteSavesActivity")
                shell("am force-stop $STAND_IN")
                val deadline = System.currentTimeMillis() + TIMEOUT_MS
                while (uploads().none { it.id !in before } &&
                    System.currentTimeMillis() < deadline
                ) {
                    Thread.sleep(POLL_MS)
                }
                if (uploads().none { it.id !in before }) fail(whyNoUpload())
            } finally {
                busy.session.close()
            }
        }

    private companion object {
        const val STAND_IN = "io.github.theprismsystem.savehalla.fakeemulator"
        const val TIMEOUT_MS = 20_000L
        const val POLL_MS = 500L
        const val LOG_CHARS = 4_000
        const val LOG_LINES = 20
    }
}
