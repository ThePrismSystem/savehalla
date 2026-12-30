package io.github.theprismsystem.savehalla.core.helper

import java.io.File
import java.io.IOException

/** Reads /data/system/packages.list, whose lines start with a package name and its UID. */
object PackagesList {
    const val PATH = "/data/system/packages.list"
    private const val SHELL = "com.android.shell"

    /** What the list at a path says about a package. */
    sealed interface Lookup {
        data class Found(
            val uid: Int,
        ) : Lookup

        data object NotInstalled : Lookup

        /** The list itself couldn't be read, so whether the package is there isn't known. */
        data class Unreadable(
            val reason: String,
        ) : Lookup
    }

    /**
     * Whether the private folders under [root] show other apps'. Android gives each app a view with only its
     * own, which a helper started from the app can share. The shell's folder is on every device.
     */
    fun showsApps(root: File): Boolean = File(root, "data/data/$SHELL").exists()

    /** [pkg]'s UID in the list at [file], telling a package that isn't there from a list that can't be read. */
    fun lookUp(
        file: File,
        pkg: String,
    ): Lookup {
        val text =
            try {
                file.readText()
            } catch (e: IOException) {
                return Lookup.Unreadable(e.message ?: e.javaClass.simpleName)
            }
        return uidOf(text, pkg)?.let { Lookup.Found(it) } ?: Lookup.NotInstalled
    }

    fun uidOf(
        text: String,
        pkg: String,
    ): Int? =
        text
            .lineSequence()
            .map { it.trim().split(Regex("\\s+")) }
            .firstOrNull { it.firstOrNull() == pkg }
            ?.getOrNull(1)
            ?.toIntOrNull()
}
