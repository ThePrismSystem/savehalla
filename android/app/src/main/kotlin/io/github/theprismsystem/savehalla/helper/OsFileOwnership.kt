package io.github.theprismsystem.savehalla.helper

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import io.github.theprismsystem.savehalla.core.helper.OwnerUnsupported
import java.io.File
import java.io.IOException

/**
 * Owner, group, mode and SELinux label through the system calls, for the helper running as root.
 * The emulator owns the folders, so each change goes through the file opened without following a
 * link: one put at the file's name in the meantime fails the open instead of handing root its target.
 * A failed call throws: [OwnerUnsupported] when the volume keeps no owners or labels (EPERM,
 * ENOTSUP), as an SD card's FAT does, and an IOException for anything else.
 */
@DeviceOnly
class OsFileOwnership : FileOwnership {
    override fun likeFile(
        model: File,
        target: File,
    ) {
        val stat = attempt(model) { Os.lstat(model.path) }
        apply(target, stat.st_uid, stat.st_gid, stat.st_mode and PERMISSIONS, label(model))
    }

    override fun likeFolder(
        folder: File,
        target: File,
    ) {
        val stat = attempt(folder) { Os.lstat(folder.path) }
        val mode = if (target.isDirectory) stat.st_mode and PERMISSIONS else stat.st_mode and FILE_PERMISSIONS
        apply(target, stat.st_uid, stat.st_gid, mode, label(folder))
    }

    /** [file]'s SELinux label, or null when it has none. */
    private fun label(file: File): ByteArray? =
        try {
            Os.getxattr(file.path, LABEL)
        } catch (e: ErrnoException) {
            if (e.errno == OsConstants.ENODATA) null else throw failure(file, e)
        }

    private fun apply(
        target: File,
        uid: Int,
        gid: Int,
        mode: Int,
        label: ByteArray?,
    ) {
        val fd = attempt(target) { Os.open(target.path, OPEN_FLAGS, 0) }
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
            Os.close(fd)
        }
    }

    private fun <T> attempt(
        file: File,
        call: () -> T,
    ): T =
        try {
            call()
        } catch (e: ErrnoException) {
            throw failure(file, e)
        }

    private fun failure(
        file: File,
        e: ErrnoException,
    ): IOException {
        val reason = "Couldn't set ${file.name}'s owner or label: ${e.message}"
        return if (e.errno in UNSUPPORTED) OwnerUnsupported(reason).apply { initCause(e) } else IOException(reason, e)
    }

    private companion object {
        const val LABEL = "security.selinux"
        val OPEN_FLAGS = OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_CLOEXEC

        /** Permission bits with setuid, setgid and sticky. */
        const val PERMISSIONS = 0b111_111_111_111

        /** What a volume without owners or labels answers. */
        val UNSUPPORTED = setOf(OsConstants.EPERM, OsConstants.ENOTSUP, OsConstants.EOPNOTSUPP)

        /** Read and write bits only: a save file is never executable or setgid. */
        const val FILE_PERMISSIONS = 0b110_110_110
    }
}
