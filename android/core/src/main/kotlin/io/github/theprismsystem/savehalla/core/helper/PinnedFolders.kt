package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes

/**
 * Folders opened one at a time from an allowed folder without following links. What the helper does
 * in an opened folder goes through [pathOf]. So a folder the emulator swaps for a link after the
 * path was checked can't send root somewhere else.
 */
interface PinnedFolders {
    /**
     * Opens the allowed folder [root], which the policy has checked, and returns its handle. A link
     * at [root] is refused with [PathRejected]. A missing folder throws [NoSuchFileException].
     */
    fun open(root: File): Int

    /**
     * Opens the folder [name] in the opened folder [dir]. A link is refused with [PathRejected]. A
     * missing name throws [NoSuchFileException] and anything but a folder [NotDirectoryException].
     */
    fun openChild(
        dir: Int,
        name: String,
    ): Int

    /**
     * [name] in the opened folder [dir], by a path that doesn't go through the folder's own path.
     * "." is the folder.
     */
    fun pathOf(
        dir: Int,
        name: String,
    ): File

    /**
     * [name] in [dir] opened for reading, or with [forWriting] for writing in place, without following a link and without waiting on a pipe,
     * or null when it isn't a regular file. A missing name throws [NoSuchFileException].
     */
    fun openRegular(
        dir: Int,
        name: String,
        forWriting: Boolean = false,
    ): FileChannel?

    fun close(dir: Int)
}

/**
 * Runs [block] in the folder that holds [file], with [file]'s name. The folder is opened from the
 * allowed folder [root] one name at a time. For [root] itself, [block] runs in [root] with ".".
 * [makeFolder] makes a folder that's missing on the way. Without it, a missing folder throws
 * [NoSuchFileException].
 */
fun <T> PinnedFolders.inFolderOf(
    root: File,
    file: File,
    makeFolder: ((dir: Int, name: String) -> Unit)? = null,
    block: (dir: Int, name: String) -> T,
): T {
    val names =
        if (file == root) {
            emptyList()
        } else {
            file.parentFile
                .relativeTo(root)
                .path
                .split(File.separatorChar)
        }
    val opened = mutableListOf(open(root))
    try {
        names.filter { it.isNotEmpty() }.forEach { name ->
            val dir = opened.last()
            opened +=
                try {
                    openChild(dir, name)
                } catch (e: NoSuchFileException) {
                    (makeFolder ?: throw e)(dir, name)
                    openChild(dir, name)
                }
        }
        return block(opened.last(), if (file == root) "." else file.name)
    } finally {
        opened.forEach(::close)
    }
}

/** Runs [block] in [folder], opened from the allowed folder [root] one name at a time. */
fun <T> PinnedFolders.inFolder(
    root: File,
    folder: File,
    block: (dir: Int) -> T,
): T =
    inFolderOf(root, folder) { dir, name ->
        if (name == ".") {
            block(dir)
        } else {
            val child = openChild(dir, name)
            try {
                block(child)
            } finally {
                close(child)
            }
        }
    }

/** [block]'s answer, or null when a name on the way to it is missing or isn't a folder. */
inline fun <T> ifThere(block: () -> T?): T? =
    try {
        block()
    } catch (ignored: NoSuchFileException) {
        null
    } catch (ignored: NotDirectoryException) {
        null
    }

/** The file system calls the helper makes as root. */
interface HelperFiles :
    PinnedFolders,
    FileOwnership

/**
 * [PinnedFolders] with java.nio, for tests and the JVM. It refuses links as it opens each folder.
 * But it holds paths, not open folders, so it can't stop a swap made after that. The helper on
 * Android pins the folders themselves.
 */
class PathFolders : PinnedFolders {
    private val opened = HashMap<Int, File>()
    private var next = 0

    override fun open(root: File): Int = keep(folderAt(root.toPath()))

    override fun openChild(
        dir: Int,
        name: String,
    ): Int = keep(folderAt(pathOf(dir, name).toPath()))

    @Synchronized
    override fun pathOf(
        dir: Int,
        name: String,
    ): File {
        val folder = checkNotNull(opened[dir]) { "Folder $dir isn't open" }
        return if (name == ".") folder else File(folder, name)
    }

    override fun openRegular(
        dir: Int,
        name: String,
        forWriting: Boolean,
    ): FileChannel? {
        val file = pathOf(dir, name).toPath()
        val attributes = Files.readAttributes(file, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        return if (attributes.isRegularFile) {
            FileChannel.open(
                file,
                if (forWriting) StandardOpenOption.WRITE else StandardOpenOption.READ,
                LinkOption.NOFOLLOW_LINKS,
            )
        } else {
            null
        }
    }

    @Synchronized
    override fun close(dir: Int) {
        opened.remove(dir)
    }

    @Synchronized
    private fun keep(folder: File): Int = (next++).also { opened[it] = folder }

    private fun folderAt(path: java.nio.file.Path): File {
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        return when {
            attributes.isSymbolicLink -> throw PathRejected(path.toString())
            !attributes.isDirectory -> throw NotDirectoryException(path.toString())
            else -> path.toFile()
        }
    }
}
