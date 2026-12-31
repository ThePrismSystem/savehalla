package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.definitions.sharingFolder

/** [pkg] and the watched emulators that keep their saves in its folder. */
@DeviceOnly
internal fun SyncGraph.sharing(pkg: String): Set<String> =
    definitions.sharingFolder(pkg, settings.read().watched, records.read().saveRoots)

/** What the locks know [pkg]'s saves by: the package and its save folder, which another build can share. */
@DeviceOnly
internal fun SyncGraph.lockKeys(pkg: String): Set<String> = setOfNotNull(pkg, records.read().saveRoots[pkg])

/** The sigil platform of the game at [path]. */
@DeviceOnly
internal fun SyncGraph.platformOf(path: String): String? =
    library
        .read()
        .games
        .firstOrNull { it.path == path }
        ?.platform
