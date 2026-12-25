package io.github.theprismsystem.savehalla.start

import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.helper.HelperMain
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Starting the helper through the app. These replace the helper scripts/device-test.sh starts
 * for the other tests, so the script runs them in its last pass, and each leaves a helper of the
 * app's version running, started from the start file the way a player would.
 */
@RunWith(AndroidJUnit4::class)
class HelperStartDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val startFile = File(Environment.getExternalStorageDirectory(), StartFile.PATH)
    private val oldStart = File(Environment.getExternalStorageDirectory(), "SaveHallaOldHelper.sh")
    private val socket = "@${context.packageName}.helper"

    private fun shell(command: String): String =
        ParcelFileDescriptor
            .AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    @After
    fun cleanUp() {
        startFile.parentFile?.deleteRecursively()
        oldStart.delete()
    }

    @Test
    fun suOutOfTheAppsReachFallsBackToTheStartFile() =
        runBlocking<Unit> {
            val launcher = SyncGraph.get(context).launcher(this)
            stopHelpers()
            // SELinux hides the emulator's su from apps, as on a phone without root.
            assertEquals(LaunchResult.NeedsPlayer(StartFile.PATH), launcher.ensureRunning(SU))
            startFromTheStartFile(launcher)
        }

    @Test
    fun aHelperOfAnotherVersionIsReplaced() =
        runBlocking<Unit> {
            val launcher = SyncGraph.get(context).launcher(this)
            stopHelpers()
            // A helper an older SaveHalla started, still running after an update.
            oldStart.writeText(
                "CLASSPATH=${context.applicationInfo.sourceDir} setsid app_process /system/bin " +
                    "--nice-name=$PROCESS ${HelperMain::class.java.name} --starter external --version $OLD_VERSION " +
                    "</dev/null >/dev/null 2>&1 &\n",
            )
            shell("su 0 sh ${oldStart.path}")
            await("the old helper") { socket in shell("cat /proc/net/unix") }
            val old = shell("pidof $PROCESS").trim()
            assertNull(launcher.running(), "an old helper counted as this version's")

            startFromTheStartFile(launcher)
            val running = shell("pidof $PROCESS").trim().split(' ')
            assertTrue(old !in running, "the old helper still runs: $running")
        }

    /** Stops any helper and waits for its socket to go. */
    private suspend fun stopHelpers() {
        // By ID: the kernel's name for the process is cut short, so pkill -x wouldn't find it.
        shell("pidof $PROCESS").split(' ').filter { it.isNotBlank() }.forEach { shell("su 0 kill ${it.trim()}") }
        await("the helper to stop") { socket !in shell("cat /proc/net/unix") }
    }

    /** Has the launcher replace whatever runs, then runs its start file as a player would. */
    private suspend fun startFromTheStartFile(launcher: HelperLauncher): HelloOk {
        assertEquals(LaunchResult.NeedsPlayer(StartFile.PATH), launcher.ensureRunning(StartFile.STARTER))
        shell("su 0 sh ${startFile.path}")
        var hello: HelloOk? = null
        await("the helper from the start file") {
            hello = launcher.running()
            hello != null
        }
        val started = checkNotNull(hello)
        assertEquals(StartFile.STARTER, started.starter)
        assertEquals(BuildConfig.VERSION_CODE.toLong(), started.helperVersionCode)
        return started
    }

    private suspend fun await(
        what: String,
        condition: suspend () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting for $what" }
            delay(POLL_MS)
        }
    }

    private companion object {
        const val SU = "su"
        const val PROCESS = "savehalla-helper"
        const val OLD_VERSION = 0
        const val WAIT_MS = 20_000L
        const val POLL_MS = 250L
    }
}
