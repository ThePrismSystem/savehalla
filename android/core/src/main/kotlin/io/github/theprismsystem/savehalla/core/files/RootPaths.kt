package io.github.theprismsystem.savehalla.core.files

import java.io.File

/**
 * Which paths only root can reach: an app's private folder, and every app's folder under Android/data. A path
 * is judged by where its `..` lead, and one through the kernel's folders, such as `/proc/self/root`, counts
 * too: the helper refuses what isn't the emulator's, where the app would open its own files.
 */
object RootPaths {
    private val INTERNAL = listOf("/data/", "/proc/", "/dev/", "/sys/")

    fun needsRoot(path: String): Boolean {
        val real = File(path).normalize().path + "/"
        return INTERNAL.any(real::startsWith) || "/Android/data/" in real
    }
}
