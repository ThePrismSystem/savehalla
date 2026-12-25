package io.github.theprismsystem.savehalla.helper

import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import java.io.IOException

/** App permissions only root can grant, run by the helper for its own app. */
@DeviceOnly
internal object AppOps {
    /** Lets the app draw over other apps, as the launch popup needs; false when appops refused. */
    fun allowOverlay(): Boolean {
        val command =
            listOf("/system/bin/cmd", "appops", "set", BuildConfig.APPLICATION_ID, "SYSTEM_ALERT_WINDOW", "allow")
        return try {
            val exit = ProcessBuilder(command).redirectErrorStream(true).start().waitFor()
            if (exit != 0) Log.w(TAG, "appops answered $exit")
            exit == 0
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't run appops", e)
            false
        }
    }

    private const val TAG = HelperNames.LOG_TAG
}
