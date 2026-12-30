package io.github.theprismsystem.savehalla.helper

import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.watch.LaunchGate
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Starts the app when the helper needs it and it isn't connected. That is when an emulator closes,
 * so the app can back up, and when one is held, so it can check RomM. `am broadcast` ends only once
 * the app has answered, up to a minute for a hold. So each runs on its own thread.
 */
@DeviceOnly
object AppWaker {
    private const val TAG = HelperNames.LOG_TAG

    fun wake(pkg: String) = broadcast(pkg, HelperNames.WAKE_ACTION, emptyList())

    fun wakeForHold(hold: LaunchGate.Hold) =
        broadcast(
            hold.pkg,
            HelperNames.HOLD_ACTION,
            listOf("--ei", HelperNames.WAKE_PID_EXTRA, hold.pid.toString()) +
                listOf("--el", HelperNames.WAKE_AT_EXTRA, hold.atMs.toString()) +
                listOf("--ez", HelperNames.WAKE_WARM_EXTRA, hold.warm.toString()),
        )

    private fun broadcast(
        pkg: String,
        action: String,
        extras: List<String>,
    ) {
        val command =
            listOf(
                // By full path: the helper runs as root and shouldn't depend on its PATH.
                "/system/bin/am",
                "broadcast",
                "--user",
                "0",
                // Reaches the app even after it was force-stopped or never opened since install.
                "--include-stopped-packages",
                "-n",
                "${BuildConfig.APPLICATION_ID}/${HelperNames.WAKE_RECEIVER}",
                "-a",
                action,
                "--es",
                HelperNames.WAKE_PACKAGE_EXTRA,
                pkg,
            ) + extras
        thread(isDaemon = true, name = "wake") {
            // A wake that doesn't arrive is a close missed until the next periodic check.
            val woke =
                runTwice({ exitCodeOf(command) }) { code ->
                    Log.w(TAG, "Waking the app for $pkg failed (exit code $code)")
                }
            if (!woke) Log.e(TAG, "Couldn't wake the app for $pkg")
        }
    }

    /** [command]'s exit code, or -1 when it couldn't be run. */
    private fun exitCodeOf(command: List<String>): Int =
        try {
            ProcessBuilder(command).redirectErrorStream(true).start().run {
                inputStream.readBytes()
                waitFor()
            }
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't run am", e)
            -1
        }
}

/**
 * Runs [attempt], which answers an exit code, once more when it fails. [failed] hears the code of
 * each failed run. True when a run succeeded.
 */
internal fun runTwice(
    attempt: () -> Int,
    failed: (Int) -> Unit,
): Boolean =
    (1..2).any {
        val code = attempt()
        if (code != 0) failed(code)
        code == 0
    }
