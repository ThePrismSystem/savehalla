package io.github.theprismsystem.savehalla.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.library.FileHasher
import io.github.theprismsystem.savehalla.core.update.ApkFacts
import java.io.File
import java.security.MessageDigest

/** What Android reads from an APK file, and what it knows of SaveHalla. */
@DeviceOnly
object ApkFiles {
    /** Null when Android can't read [file] as an APK. */
    fun read(
        context: Context,
        file: File,
    ): ApkFacts? {
        val manager = context.packageManager

        // The first versions of Android 13 read the signers of a file only for the old flag.
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageArchiveInfo(file.path, flags)
        }?.let(::factsOf)
    }

    fun installed(context: Context): ApkFacts {
        val manager = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        return factsOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                manager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                manager.getPackageInfo(context.packageName, flags)
            },
        )
    }

    private fun factsOf(info: PackageInfo): ApkFacts {
        @Suppress("DEPRECATION")
        val signers = (info.signingInfo?.apkContentsSigners ?: info.signatures).orEmpty().map { hex(it.toByteArray()) }
        return ApkFacts(info.packageName, info.longVersionCode, signers.toSet())
    }

    private fun hex(certificate: ByteArray): String =
        FileHasher.hex(MessageDigest.getInstance("SHA-256").digest(certificate))
}
