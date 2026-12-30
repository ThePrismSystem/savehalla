package io.github.theprismsystem.savehalla.helper

import android.util.Log
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import java.io.IOException

/** What only root can grant or see of apps' permissions, run by the helper. */
@DeviceOnly
internal object AppOps {
    /** Lets the helper's own app draw over other apps, as the launch popup needs. False when appops refused. */
    fun allowOverlay(): Boolean =
        output("/system/bin/cmd", "appops", "set", BuildConfig.APPLICATION_ID, "SYSTEM_ALERT_WINDOW", "allow") != null

    /** The folders the player gave [pkg] access to, or null when Android doesn't say. */
    fun grants(pkg: String): FolderGrants? {
        val trees = output("/system/bin/dumpsys", "activity", "permissions")?.let { FolderGrants.treesIn(it, pkg) }
        val op = output("/system/bin/cmd", "appops", "get", pkg, "MANAGE_EXTERNAL_STORAGE")
        return if (trees == null || op == null) null else FolderGrants(trees, "MANAGE_EXTERNAL_STORAGE: allow" in op)
    }

    /** What [command] prints, or null when it fails. */
    private fun output(vararg command: String): String? =
        try {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            val exit = process.waitFor()
            if (exit != 0) Log.w(TAG, "${command.take(2).joinToString(" ")} answered $exit")
            text.takeIf { exit == 0 }
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't run ${command.first()}", e)
            null
        }

    private const val TAG = HelperNames.LOG_TAG
}
