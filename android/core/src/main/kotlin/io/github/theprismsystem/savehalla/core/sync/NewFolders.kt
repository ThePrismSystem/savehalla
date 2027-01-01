package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.foldersOf

/** A run found saves in folders that its caller didn't lock. */
internal class NewFolders : Exception()

/**
 * Notes [folders], all that [pkg]'s run will read and write, before it does. Other emulators that save in one of them
 * then wait for this run, and this one for theirs. Throws when [stop] says so and some weren't known.
 */
internal fun SyncStores.noteFolders(
    pkg: String,
    folders: Set<String>,
    stop: StopWhen,
) {
    val known = records.read()
    if (known.groupFolders[pkg] != folders) {
        records.update { it.copy(groupFolders = it.groupFolders + (pkg to folders)) }
    }
    if (stop.foldersAreNew && !known.foldersOf(pkg).containsAll(folders)) throw NewFolders()
}
