package io.github.theprismsystem.savehalla.helper

import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import java.io.IOException

/**
 * Starts the app when the helper needs it and it isn't connected: when an emulator closes, so it
 * can back up, and when one is held, so it can check RomM.
 */
@DeviceOnly
object AppWaker {
    fun wake(pkg: String) = broadcast(pkg, HelperNames.WAKE_ACTION, emptyList())

    fun wakeForHold(
        pkg: String,
        pid: Int,
    ) = broadcast(pkg, HelperNames.HOLD_ACTION, listOf("--ei", HelperNames.WAKE_PID_EXTRA, pid.toString()))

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
        try {
            ProcessBuilder(command).redirectErrorStream(true).start().waitFor()
        } catch (e: IOException) {
            Log.w("SaveHallaHelper", "Couldn't wake the app for $pkg", e)
        }
    }
}
