package io.github.theprismsystem.savehalla.core.files

import java.io.File

/**
 * Clears what work that was killed left in the cache folder: the files directly in it, which are all temporary, and
 * those in its [FOLDERS]. Files newer than a day stay, as they can be of work that goes on now.
 */
object Leftovers {
    /** Where syncs, pulls and copies between emulators keep their files while they work. */
    private val FOLDERS = listOf("backup", "pull", "share")
    private const val KEEP_MS = 24 * 60 * 60 * 1000L

    fun clear(
        cache: File,
        now: Long,
    ) {
        val files = cache.listFiles().orEmpty().filter { it.isFile } + FOLDERS.flatMap { File(cache, it).walk() }
        files.filter { it.isFile && now - it.lastModified() > KEEP_MS }.forEach { it.delete() }
    }
}
