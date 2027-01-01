package io.github.theprismsystem.savehalla.core.games

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.library.LocalGame

/**
 * The [packages] that have a save of [game], in groups that play the very same save, as two emulators do whose
 * settings name one folder, or those SaveHalla keeps the [same]. The one that synced last comes first in its group.
 */
internal fun SyncRecords.bySave(
    game: LocalGame,
    packages: List<String>,
    same: Set<String> = emptySet(),
): List<List<String>> {
    val groups = mutableListOf<MutableList<String>>()
    packages.sortedByDescending { game(it, game.path)?.syncedAtMs ?: 0 }.forEach { pkg ->
        val same = groups.firstOrNull { group -> group.any { (it in same && pkg in same) || isOneSave(game, it, pkg) } }
        if (same != null) same += pkg else groups += mutableListOf(pkg)
    }
    return groups
}

private val GameRecord.syncedAtMs get() = maxOf(uploadedAtMs ?: 0, pulledAtMs ?: 0)

/**
 * Whether both keep a file of the same name in one folder.
 * Emulators that share a folder can name theirs differently.
 */
private fun SyncRecords.isOneSave(
    game: LocalGame,
    a: String,
    b: String,
): Boolean {
    val one = game(a, game.path)
    val other = game(b, game.path)
    return one != null &&
        other != null &&
        one.foldersWith(game.titleId).any { it in other.foldersWith(game.titleId) } &&
        one.fileNames.any { it in other.fileNames }
}

/** The folders the save is in. One that holds a folder for each game counts as this game's folder too. */
private fun GameRecord.foldersWith(titleId: String): Set<String> =
    saveFolders + if (titleId.isEmpty()) emptyList() else saveFolders.map { "$it/$titleId" }

private val GameRecord.fileNames get() = snapshot.keys.map { it.substringAfterLast('/') }.toSet()
