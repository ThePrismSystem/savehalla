package io.github.theprismsystem.savehalla.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.update.AppVersion
import io.github.theprismsystem.savehalla.core.update.AutoBlock
import io.github.theprismsystem.savehalla.core.update.GitHubReleases
import io.github.theprismsystem.savehalla.core.update.UpdateDownload
import io.github.theprismsystem.savehalla.core.update.UpdateState
import io.github.theprismsystem.savehalla.core.update.Updater
import io.github.theprismsystem.savehalla.core.update.autoBlock
import okhttp3.OkHttpClient
import java.io.File

/** SaveHalla's updates on this device. */
@DeviceOnly
class AppUpdates(
    private val context: Context,
    internal val store: JsonFileStore<UpdateState>,
    http: OkHttpClient,
) {
    val installed = AppVersion(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong())
    private val releases = GitHubReleases(http)

    val updater =
        Updater(
            store,
            releases,
            UpdateDownload(releases, File(context.filesDir, "updates"), { ApkFiles.read(context, it) }) {
                ApkFiles.installed(context)
            },
            SessionInstaller(context),
            installed,
            System::currentTimeMillis,
        )

    /** Why SaveHalla can't update itself without the player, or null when it can. */
    fun block(settings: Settings): AutoBlock? =
        autoBlock(
            settings.starter == StartFile.STARTER,
            installer(),
            context.packageName,
            asks,
            mayInstall || !settings.autoUpdate,
        )

    /** Whether the player lets SaveHalla install apps. */
    val mayInstall: Boolean get() = context.packageManager.canRequestPackageInstalls()

    /** Whether Android will ask before it installs an update. Android 12 and later let an app update itself. */
    val asks: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S

    private fun installer(): String? =
        try {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
}
