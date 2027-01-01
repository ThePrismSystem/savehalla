package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.foldersOf
import io.github.theprismsystem.savehalla.core.definitions.sharingAnyFolder

/** [pkg] and the watched emulators that keep saves in a folder of its. */
@DeviceOnly
internal fun SyncGraph.sharing(pkg: String): Set<String> =
    definitions.sharingAnyFolder(pkg, settings.read().watched, records.read())

/** What the locks know [pkg]'s saves by: the package and its save folders, which another emulator can share. */
@DeviceOnly
internal fun SyncGraph.lockKeys(pkg: String): Set<String> = records.read().foldersOf(pkg) + pkg

/** The sigil platform of the game at [path]. */
@DeviceOnly
internal fun SyncGraph.platformOf(path: String): String? =
    library
        .read()
        .games
        .firstOrNull { it.path == path }
        ?.platform
