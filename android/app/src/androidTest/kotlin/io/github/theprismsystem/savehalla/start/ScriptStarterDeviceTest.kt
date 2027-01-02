package io.github.theprismsystem.savehalla.start

import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.Stop
import io.github.theprismsystem.savehalla.core.start.StartCommand
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.shell
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Needs the helper scripts/device-test.sh starts as root. Running the start file's line with su
 * stands in for the firmware's "Run script as Root" menu, which the emulator doesn't have.
 */
@RunWith(AndroidJUnit4::class)
class ScriptStarterDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val file = File(Environment.getExternalStorageDirectory(), StartFile.PATH)
    private val command = StartCommand.build(context.packageName, StartFile.STARTER, BuildConfig.VERSION_CODE.toLong())

    @After
    fun cleanUp() {
        file.parentFile?.deleteRecursively()
    }

    private suspend fun awaitHelper(launcher: HelperLauncher): HelloOk? {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            launcher.running()?.let { return it }
            delay(POLL_MS)
        }
        return null
    }

    @Test
    fun writesTheStartFileAndWaitsForThePlayer() =
        runBlocking {
            val launcher = SyncGraph.get(context).launcher(this)
            val first = launcher.ensureRunning(null) as? LaunchResult.Running
            assumeTrue("run through scripts/device-test.sh", first != null)
            try {
                first!!.session.call { Stop(it) }
            } catch (_: IOException) {
                // It went away while answering.
            }
            first!!.session.close()
            val deadline = System.currentTimeMillis() + WAIT_MS
            while (launcher.running() != null && System.currentTimeMillis() < deadline) delay(POLL_MS)

            // Nobody asked for it, so no file waits to be changed.
            assertEquals(LaunchResult.NeedsTap, launcher.ensureRunning(StartFile.STARTER))
            assertFalse(file.exists())

            assertEquals(
                LaunchResult.NeedsPlayer(StartFile.PATH),
                launcher.ensureRunning(StartFile.STARTER, byPlayer = true),
            )
            assertEquals(StartFile.text(command), file.readText())

            shell("su 0 sh ${file.path}")
            assertEquals(StartFile.STARTER, awaitHelper(launcher)?.starter, "the start file didn't start the helper")
            // Left there, it could be changed and chosen again.
            assertFalse(file.exists())
        }

    @Test
    fun rewritesAStartFileSomeoneChanged() =
        runBlocking {
            val starter = ScriptStarter()
            assertEquals(StartResult.NeedsPlayer(StartFile.PATH), starter.start(command))
            // Another user overwrites it. The shell takes commands without quoting, so this copies
            // a file.
            shell("cp /system/etc/hosts ${file.path}")
            assertEquals(File("/system/etc/hosts").readText(), file.readText())

            assertEquals(StartResult.NeedsPlayer(StartFile.PATH), starter.start(command))
            assertEquals(StartFile.text(command), file.readText())
        }

    @Test
    fun aStartFileLeftOverIsDeletedAndANewOneIsNot() =
        runBlocking {
            val starter = ScriptStarter()
            starter.start(command)
            assertTrue(starter.deleteLeftOver())
            assertTrue(file.exists())
            check(file.setLastModified(System.currentTimeMillis() - 2 * StartFile.KEPT_MS))
            assertFalse(starter.deleteLeftOver())
            assertFalse(file.exists())
        }

    private companion object {
        const val WAIT_MS = 20_000L
        const val POLL_MS = 250L
    }
}
