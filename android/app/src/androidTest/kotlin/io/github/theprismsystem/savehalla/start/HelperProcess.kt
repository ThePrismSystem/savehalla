package io.github.theprismsystem.savehalla.start

import android.app.Instrumentation
import android.os.Environment
import android.os.ParcelFileDescriptor
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.start.StartFile
import kotlinx.coroutines.delay
import java.io.File
import kotlin.test.assertEquals

/** Stops the root helper and starts it from the start file, for the tests that need it to go away. */
internal class HelperProcess(
    private val instrumentation: Instrumentation,
) {
    val startFile = File(Environment.getExternalStorageDirectory(), StartFile.PATH)
    val socket = "@${instrumentation.targetContext.packageName}.helper"

    fun shell(command: String): String =
        ParcelFileDescriptor
            .AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    fun ids(): List<String> = shell("pidof $NAME").trim().split(' ').filter { it.isNotBlank() }

    /** Kills any helper without waiting. */
    fun kill() {
        // By ID: the kernel's name for the process is cut short, so pkill -x wouldn't find it.
        ids().forEach { shell("su 0 kill -9 $it") }
    }

    /** Stops any helper and waits for its socket to go. */
    suspend fun stop() {
        ids().forEach { shell("su 0 kill $it") }
        await("the helper to stop") { socket !in shell("cat /proc/net/unix") }
    }

    /** Has the launcher replace whatever runs, then runs its start file as a player would. */
    suspend fun startFromTheStartFile(launcher: HelperLauncher): HelloOk {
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

    suspend fun await(
        what: String,
        condition: suspend () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "timed out waiting for $what" }
            delay(POLL_MS)
        }
    }

    companion object {
        const val NAME = "savehalla-helper"
        private const val WAIT_MS = 20_000L
        private const val POLL_MS = 250L
    }
}
