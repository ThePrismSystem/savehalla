package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.files.FolderWalk
import io.github.theprismsystem.savehalla.core.files.Walked

/** The files directly in the root and everything under the save and state folders, relative to the root. */
internal suspend fun snapshot(
    root: String,
    folders: List<String>,
    access: SaveRootAccess,
): SaveSnapshot {
    val top = access.walk(root, 1)
    val below = folders.map { folder -> folder to access.walk("$root/$folder", FolderWalk.MAX_DEPTH) }
    val entries =
        top?.entries.orEmpty().filter { !it.isDirectory } +
            below.flatMap { (folder, walked) -> walked?.entries.orEmpty().map { it.copy(path = "$folder/${it.path}") } }
    val truncated = top?.truncated == true || below.any { (_, walked) -> walked?.truncated == true }
    val empty = below.flatMap { (folder, walked) -> walked?.emptyFolders().orEmpty().map { "$folder/$it" } }.toSet()
    return SaveSnapshot(entries.associateBy { it.path }, truncated, empty)
}

/** The folders with nothing in them; what's in one at [FolderWalk.MAX_DEPTH] wasn't looked at. */
private fun Walked.emptyFolders(): List<String> {
    val holding = entries.map { it.path.substringBeforeLast('/', "") }.toSet()
    return entries
        .filter { it.isDirectory && it.path !in holding && it.path.count { c -> c == '/' } < FolderWalk.MAX_DEPTH - 1 }
        .map { it.path }
}
