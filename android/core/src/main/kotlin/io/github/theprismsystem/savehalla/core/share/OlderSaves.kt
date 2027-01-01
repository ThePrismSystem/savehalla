package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.sync.SafetyCopy

/**
 * The slots in RomM with the older saves of the game at [path], as [pkg] plays it. A game whose saves are kept the
 * same also has those of its other emulators in [records].
 */
fun Settings.olderSlots(
    deviceId: String,
    path: String,
    pkg: String?,
    records: SyncRecords,
): List<String> {
    val others = if (sameSaves.keeps(path)) records.recordsOf(path).keys else emptySet()
    return (listOf(pkg) + others).distinct().flatMap { allVersionSlots(deviceId, it) }.distinct()
}

/**
 * These copies of the game at [path] that can go back while the player looks at it in [pkg], each with the emulator
 * it is from. Another emulator's only can when it is turned on and the game's saves are kept the same, since [pkg]
 * then gets it too.
 */
fun List<SafetyCopy>.restorable(
    path: String,
    pkg: String,
    records: SyncRecords,
    settings: Settings,
): Map<SafetyCopy, String> {
    val known = records.recordsOf(path)
    return associateWith { copy ->
        val owners = known.filterValues { it.hasFilesOf(copy) }.keys
        if (pkg in owners || owners.isEmpty()) pkg else owners.find { it in settings.watched } ?: owners.first()
    }.filterValues { it == pkg || (it in settings.watched && settings.sameSaves.keeps(path)) }
}

private fun SyncRecords.recordsOf(path: String): Map<String, GameRecord> =
    games.filterKeys { it.path == path }.mapKeys { it.key.pkg }

/** Whether a file of [copy] was where this record has the save or a save state. */
private fun GameRecord.hasFilesOf(copy: SafetyCopy): Boolean {
    val folders = saveFolders + states.values.mapNotNull { it.folder }
    return (copy.paths.map { "${copy.root}/$it" } + copy.moved.values).any { file ->
        file in savePlaces || folders.any { file.startsWith("$it/") }
    }
}
