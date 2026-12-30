package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.files.FolderWalk
import io.github.theprismsystem.savehalla.core.files.Walked

/**
 * Everything under the save and state [folders], relative to the root, and with [withRoot] the files directly
 * in it. The root of a RetroArch core's folders is only what they have in common. When they are on two storage
 * volumes that is /storage, which no app can list.
 */
internal suspend fun snapshot(
    root: String,
    folders: List<String>,
    access: SaveRootAccess,
    withRoot: Boolean,
): SaveSnapshot {
    val top = if (withRoot) access.walk(root, 1) else null
    val below = folders.map { folder -> folder to access.walk("$root/$folder", FolderWalk.MAX_DEPTH) }
    val entries =
        top?.entries.orEmpty().filter { !it.isDirectory } +
            below.flatMap { (folder, walked) -> walked?.entries.orEmpty().map { it.copy(path = "$folder/${it.path}") } }
    val truncated = top?.truncated == true || below.any { (_, walked) -> walked?.truncated == true }
    val empty = below.flatMap { (folder, walked) -> walked?.emptyFolders().orEmpty().map { "$folder/$it" } }.toSet()
    return SaveSnapshot(entries.filterNot { it.path.isLock() }.associateBy { it.path }, truncated, empty)
}

/** A file, or what is in a folder, that Peanuts and its forks keep beside a game's save while the game runs. */
private fun String.isLock(): Boolean = split('/').any(LOCK::matches)

private val LOCK = Regex("""[0-9A-F]{16}\.(lock|work)""", RegexOption.IGNORE_CASE)

/** The folders with nothing in them. What's in one at [FolderWalk.MAX_DEPTH] wasn't looked at. */
private fun Walked.emptyFolders(): List<String> {
    val holding = entries.map { it.path.substringBeforeLast('/', "") }.toSet()
    return entries
        .filter { it.isDirectory && it.path !in holding && it.path.count { c -> c == '/' } < FolderWalk.MAX_DEPTH - 1 }
        .map { it.path }
}
