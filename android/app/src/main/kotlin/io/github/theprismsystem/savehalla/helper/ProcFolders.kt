package io.github.theprismsystem.savehalla.helper

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.FileOwnership
import io.github.theprismsystem.savehalla.core.helper.HelperFiles
import io.github.theprismsystem.savehalla.core.helper.PathRejected
import io.github.theprismsystem.savehalla.core.helper.PinnedFolders
import java.io.File
import java.io.FileDescriptor
import java.nio.channels.FileChannel
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.util.concurrent.ConcurrentHashMap

/**
 * [PinnedFolders] on open folder descriptors. Os has no openat, but a path through
 * /proc/self/fd/<n> starts at the folder that descriptor holds, wherever the folder has moved
 * since. So opening `/proc/self/fd/<n>/<name>` with O_NOFOLLOW is openat for a single name.
 */
@DeviceOnly
class ProcFolders : PinnedFolders {
    private val opened = ConcurrentHashMap<Int, ParcelFileDescriptor>()

    override fun open(root: File): Int = keep(folder(root.path))

    override fun openChild(
        dir: Int,
        name: String,
    ): Int = keep(folder(pathOf(dir, name).path))

    override fun pathOf(
        dir: Int,
        name: String,
    ): File = File("/proc/self/fd/$dir/$name")

    override fun openRegular(
        dir: Int,
        name: String,
        forWriting: Boolean,
    ): FileChannel? {
        val fd = openNoFollow(pathOf(dir, name).path, if (forWriting) OsConstants.O_WRONLY else OsConstants.O_RDONLY)
        if (!isA(fd, OsConstants::S_ISREG)) {
            Os.close(fd)
            return null
        }
        val file = adopt(fd)
        return if (forWriting) {
            ParcelFileDescriptor.AutoCloseOutputStream(file).channel
        } else {
            ParcelFileDescriptor.AutoCloseInputStream(file).channel
        }
    }

    override fun close(dir: Int) {
        opened.remove(dir)?.close()
    }

    private fun folder(path: String): FileDescriptor {
        val fd = openNoFollow(path)
        if (!isA(fd, OsConstants::S_ISDIR)) {
            Os.close(fd)
            throw NotDirectoryException(path)
        }
        return fd
    }

    private fun keep(fd: FileDescriptor): Int {
        val kept = adopt(fd)
        opened[kept.fd] = kept
        return kept.fd
    }

    /** [fd] as a descriptor that closes itself. [fd] is closed. */
    private fun adopt(fd: FileDescriptor): ParcelFileDescriptor =
        try {
            ParcelFileDescriptor.dup(fd)
        } finally {
            Os.close(fd)
        }

    private fun isA(
        fd: FileDescriptor,
        type: (Int) -> Boolean,
    ): Boolean =
        try {
            type(Os.fstat(fd).st_mode)
        } catch (e: ErrnoException) {
            Os.close(fd)
            throw e.rethrowAsIOException()
        }

    /**
     * Opens [path] as [mode] says without following a link at its last name. O_NONBLOCK keeps a pipe
     * left at the name from stalling the open. It changes nothing for files and folders.
     */
    private fun openNoFollow(
        path: String,
        mode: Int = OsConstants.O_RDONLY,
    ): FileDescriptor =
        try {
            Os.open(path, FLAGS or mode, 0)
        } catch (e: ErrnoException) {
            throw when (e.errno) {
                OsConstants.ENOENT -> NoSuchFileException(path).apply { initCause(e) }
                OsConstants.ELOOP -> PathRejected(path).apply { initCause(e) }
                else -> e.rethrowAsIOException()
            }
        }

    private companion object {
        val FLAGS = OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK or OsConstants.O_CLOEXEC
    }
}

/** The helper's file system calls on the device. */
@DeviceOnly
class OsHelperFiles :
    HelperFiles,
    PinnedFolders by ProcFolders(),
    FileOwnership by OsFileOwnership()
