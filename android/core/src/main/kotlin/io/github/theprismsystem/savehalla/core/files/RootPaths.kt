package io.github.theprismsystem.savehalla.core.files

import java.io.File
import java.io.IOException

/**
 * Which paths only root can reach: an app's private folder, and every app's folder under
 * Android/data. A path is judged by where its `..` lead, in the text and through links, as
 * `/system/vendor/..` is `/`. One through the kernel's folders, such as
 * `/proc/self/root`, counts too. The helper refuses what isn't the emulator's, where the app would
 * open its own files.
 */
object RootPaths {
    private val INTERNAL = listOf("/data/", "/proc/", "/dev/", "/sys/")

    fun needsRoot(path: String): Boolean {
        val file = File(path)
        return isInternal(file.normalize()) || (".." in path && resolved(file)?.let(::isInternal) != false)
    }

    /** Where [file] leads through every link, or null when Android can't tell. */
    private fun resolved(file: File): File? =
        try {
            file.canonicalFile
        } catch (_: IOException) {
            null
        }

    private fun isInternal(file: File): Boolean {
        val real = file.path + "/"
        return INTERNAL.any(real::startsWith) || "/Android/data/" in real
    }
}
