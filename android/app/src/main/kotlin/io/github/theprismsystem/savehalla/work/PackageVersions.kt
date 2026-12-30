package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.emulators.InstalledApp

/** Installed apps' versions and names, read through the manifest's package queries. */
@DeviceOnly
object PackageVersions {
    /** The version name of [pkg], or null when it isn't installed. */
    fun of(
        context: Context,
        pkg: String,
    ): String? = app(context, pkg)?.version

    /** The version and name of [pkg], or null when it isn't installed. */
    fun app(
        context: Context,
        pkg: String,
    ): InstalledApp? =
        try {
            val manager = context.packageManager
            val info =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    manager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    manager.getPackageInfo(pkg, 0)
                }
            val label = info.applicationInfo?.loadLabel(manager)?.toString()
            InstalledApp(info.versionName.orEmpty(), label ?: pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
}
