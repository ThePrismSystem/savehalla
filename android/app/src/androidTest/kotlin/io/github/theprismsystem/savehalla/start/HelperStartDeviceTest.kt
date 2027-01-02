package io.github.theprismsystem.savehalla.start

import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.helper.HelperMain
import io.github.theprismsystem.savehalla.shell
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Starting the helper through the app. These replace the helper that scripts/device-test.sh starts
 * for the other tests, so the script runs them in its last pass. Each test leaves a helper of the
 * app's version running, started from the start file the way a player would.
 */
@RunWith(AndroidJUnit4::class)
class HelperStartDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val helper = HelperProcess(instrumentation)
    private val oldStart = File(Environment.getExternalStorageDirectory(), "SaveHallaOldHelper.sh")

    @After
    fun cleanUp() {
        helper.startFile.parentFile?.deleteRecursively()
        oldStart.delete()
    }

    @Test
    fun suOutOfTheAppsReachFallsBackToTheStartFile() =
        runBlocking<Unit> {
            val launcher = SyncGraph.get(context).launcher(this)
            helper.stop()
            // SELinux hides the emulator's su from apps, as on a phone without root.
            assertEquals(LaunchResult.NeedsPlayer(StartFile.PATH), launcher.ensureRunning(SU, byPlayer = true))
            helper.startFromTheStartFile(launcher)
        }

    @Test
    fun aHelperOfAnotherVersionIsReplaced() =
        runBlocking<Unit> {
            val launcher = SyncGraph.get(context).launcher(this)
            helper.stop()
            // A helper an older SaveHalla started, still running after an update.
            oldStart.writeText(
                "CLASSPATH=${context.applicationInfo.sourceDir} setsid app_process /system/bin " +
                    "--nice-name=${HelperProcess.NAME} ${HelperMain::class.java.name} " +
                    "--starter external --version $OLD_VERSION " +
                    "</dev/null >/dev/null 2>&1 &\n",
            )
            shell("su 0 sh ${oldStart.path}")
            helper.await("the old helper") { helper.socket in shell("cat /proc/net/unix") }
            // For a moment, the process that becomes the helper's logcat has the helper's name too.
            var old = ""
            helper.await("one old helper") { helper.ids().singleOrNull()?.also { old = it } != null }
            assertNull(launcher.running(), "an old helper counted as this version's")

            helper.startFromTheStartFile(launcher)
            val running = helper.ids()
            assertTrue(old !in running, "the old helper still runs: $running")
        }

    private companion object {
        const val SU = "su"
        const val OLD_VERSION = 0
    }
}
