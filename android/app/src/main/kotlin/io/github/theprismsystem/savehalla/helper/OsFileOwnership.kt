package io.github.theprismsystem.savehalla.helper

import android.system.ErrnoException
import android.system.Os
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import java.io.File

/**
 * Owner, group, mode and SELinux label through the system calls, for the helper running as root.
 * A volume that has no owners or labels (an SD card's FAT) refuses the calls; that is logged and
 * left, since there the emulator can read the file anyway.
 */
@DeviceOnly
class OsFileOwnership : FileOwnership {
    override fun likeFile(
        model: File,
        target: File,
    ) {
        val stat = Os.stat(model.path)
        apply(target, stat.st_uid, stat.st_gid, stat.st_mode and PERMISSIONS, label(model))
    }

    override fun likeFolder(
        folder: File,
        target: File,
    ) {
        val stat = Os.stat(folder.path)
        val mode = if (target.isDirectory) stat.st_mode and PERMISSIONS else stat.st_mode and FILE_PERMISSIONS
        apply(target, stat.st_uid, stat.st_gid, mode, label(folder))
    }

    private fun label(file: File): ByteArray? = attempt(file) { Os.getxattr(file.path, LABEL) }

    private fun apply(
        target: File,
        uid: Int,
        gid: Int,
        mode: Int,
        label: ByteArray?,
    ) {
        attempt(target) { Os.chown(target.path, uid, gid) }
        attempt(target) { Os.chmod(target.path, mode) }
        label?.let { attempt(target) { Os.setxattr(target.path, LABEL, it, 0) } }
    }

    private fun <T> attempt(
        file: File,
        call: () -> T,
    ): T? =
        try {
            call()
        } catch (e: ErrnoException) {
            Log.w(TAG, "Couldn't set ${file.name}'s owner or label: ${e.message}")
            null
        }

    private companion object {
        const val TAG = "SaveHallaHelper"
        const val LABEL = "security.selinux"

        /** Permission bits with setuid, setgid and sticky. */
        const val PERMISSIONS = 0b111_111_111_111

        /** Read and write bits only: a save file is never executable or setgid. */
        const val FILE_PERMISSIONS = 0b110_110_110
    }
}
