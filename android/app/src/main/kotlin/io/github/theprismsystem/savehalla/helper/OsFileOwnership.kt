package io.github.theprismsystem.savehalla.helper

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import java.io.File

/**
 * Owner, group, mode and SELinux label through the system calls, for the helper running as root.
 * The emulator owns the folders, so each change goes through the file opened without following a
 * link: one put at the file's name in the meantime fails the open instead of handing root its target.
 * A volume that has no owners or labels (an SD card's FAT) refuses the calls; that is logged and
 * left, since there the emulator can read the file anyway.
 */
@DeviceOnly
class OsFileOwnership : FileOwnership {
    override fun likeFile(
        model: File,
        target: File,
    ) {
        val stat = attempt(model) { Os.lstat(model.path) } ?: return
        apply(target, stat.st_uid, stat.st_gid, stat.st_mode and PERMISSIONS, label(model))
    }

    override fun likeFolder(
        folder: File,
        target: File,
    ) {
        val stat = attempt(folder) { Os.lstat(folder.path) } ?: return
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
        val fd = attempt(target) { Os.open(target.path, OPEN_FLAGS, 0) } ?: return
        try {
            attempt(target) { Os.fchown(fd, uid, gid) }
            attempt(target) { Os.fchmod(fd, mode) }
            // There's no fsetxattr in Os; the descriptor's /proc link names the file that was opened.
            label?.let { bytes ->
                ParcelFileDescriptor
                    .dup(
                        fd,
                    ).use { attempt(target) { Os.setxattr("/proc/self/fd/${it.fd}", LABEL, bytes, 0) } }
            }
        } finally {
            attempt(target) { Os.close(fd) }
        }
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
        val OPEN_FLAGS = OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_CLOEXEC

        /** Permission bits with setuid, setgid and sticky. */
        const val PERMISSIONS = 0b111_111_111_111

        /** Read and write bits only: a save file is never executable or setgid. */
        const val FILE_PERMISSIONS = 0b110_110_110
    }
}
