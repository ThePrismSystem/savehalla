package io.github.theprismsystem.savehalla.helper

import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import java.io.IOException

/** Starts the app when an emulator closes and the app isn't connected, so it can back up. */
@DeviceOnly
object AppWaker {
    fun wake(pkg: String) {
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
                HelperNames.WAKE_ACTION,
                "--es",
                HelperNames.WAKE_PACKAGE_EXTRA,
                pkg,
            )
        try {
            ProcessBuilder(command).redirectErrorStream(true).start().waitFor()
        } catch (e: IOException) {
            Log.w("SaveHallaHelper", "Couldn't wake the app for $pkg", e)
        }
    }
}
