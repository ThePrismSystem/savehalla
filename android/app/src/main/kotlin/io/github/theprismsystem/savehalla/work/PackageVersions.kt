package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.theprismsystem.savehalla.DeviceOnly

/** Installed app versions, read through the manifest's package queries. */
@DeviceOnly
object PackageVersions {
    /** The version name of [pkg], or null when it isn't installed. */
    fun of(
        context: Context,
        pkg: String,
    ): String? =
        try {
            val manager = context.packageManager
            val info =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    manager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    manager.getPackageInfo(pkg, 0)
                }
            info.versionName.orEmpty()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
}
