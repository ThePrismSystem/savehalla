package io.github.theprismsystem.savehalla.helper

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import io.github.theprismsystem.savehalla.core.helper.OwnerUnsupported
import java.io.File
import java.io.FileDescriptor
import java.io.IOException

/**
 * Owner, group, mode and SELinux label through the system calls, for the helper running as root.
 * The emulator owns the folders, so each change goes through the file opened without following a
 * link. A link put at the file's name in the meantime then fails the open, and root never reaches
 * its target.
 *
 * A failed call throws. It is [OwnerUnsupported] when the volume keeps no owners or labels (EPERM,
 * ENOTSUP), as an SD card's FAT does, and an IOException for anything else.
 */
@DeviceOnly
class OsFileOwnership : FileOwnership {
    override fun likeFile(
        model: File,
        target: File,
    ) {
        val like = looksOf(model)
        apply(target, like, like.mode and PERMISSIONS)
    }

    override fun likeFolder(
        folder: File,
        target: File,
    ) {
        val like = looksOf(folder)
        apply(target, like, like.mode and if (target.isDirectory) PERMISSIONS else FILE_PERMISSIONS)
    }

    @DeviceOnly
    private class Looks(
        val uid: Int,
        val gid: Int,
        val mode: Int,
        val label: ByteArray?,
    )

    /** [file]'s owner, mode and label, all read from the one file opened, never a link's target. */
    private fun looksOf(file: File): Looks =
        opened(file) { fd, path ->
            val stat = Os.fstat(fd)
            val label =
                try {
                    Os.getxattr(path, LABEL)
                } catch (e: ErrnoException) {
                    if (e.errno == OsConstants.ENODATA) null else throw e
                }
            Looks(stat.st_uid, stat.st_gid, stat.st_mode, label)
        }

    private fun apply(
        target: File,
        like: Looks,
        mode: Int,
    ) = opened(target) { fd, path ->
        Os.fchown(fd, like.uid, like.gid)
        Os.fchmod(fd, mode)
        like.label?.let { Os.setxattr(path, LABEL, it, 0) }
    }

    /**
     * [block] with [file] opened, and the path of its descriptor: Os has no fgetxattr or fsetxattr, and the
     * descriptor's /proc link names the file that was opened.
     */
    private fun <T> opened(
        file: File,
        block: (FileDescriptor, String) -> T,
    ): T =
        try {
            val fd = Os.open(file.path, OPEN_FLAGS, 0)
            try {
                ParcelFileDescriptor.dup(fd).use { block(fd, "/proc/self/fd/${it.fd}") }
            } finally {
                Os.close(fd)
            }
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

        // O_NONBLOCK keeps a pipe left at the name from stalling the open.
        val OPEN_FLAGS =
            OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK or OsConstants.O_CLOEXEC

        /** Permission bits with setuid, setgid and sticky. */
        const val PERMISSIONS = 0b111_111_111_111

        /** What a volume without owners or labels answers. */
        val UNSUPPORTED = setOf(OsConstants.EPERM, OsConstants.ENOTSUP, OsConstants.EOPNOTSUPP)

        /** Read and write bits only: a save file is never executable or setgid. */
        const val FILE_PERMISSIONS = 0b110_110_110
    }
}
