package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.settings.Settings

/**
 * The folders to scan for games: the player's and those the emulators' settings name. One inside another is
 * left out, as the scan of the other finds its games. A folder that goes by a link to the shared storage has its real
 * name when another of these in it has, as the records go by the paths of the games.
 */
internal fun Settings.scanFolders(): Set<String> {
    val all = (gameFolders + emulatorFolders.values.flatten()).map { it.trimEnd('/') }.distinct()
    val byReal = all.groupBy(DocumentTree::real)
    val tops = byReal.filterKeys { folder -> byReal.keys.none { folder.isScannedWith(it) } }
    return tops
        .map { (real, names) ->
            names.singleOrNull()?.takeIf { name -> all.none { it != name && it.startsWith("$real/") } } ?: real
        }.toSet()
}

/** Whether a scan of [above] goes into this folder below it. It passes over hidden and private folders. */
private fun String.isScannedWith(above: String): Boolean =
    startsWith("$above/") &&
        removePrefix("$above/").split('/').none { it.startsWith(".") } &&
        (!PRIVATE.containsMatchIn("$this/") || PRIVATE.containsMatchIn("$above/"))

/** Whether this folder is below [above], but a scan of that one passes over it. */
internal fun String.isApartFrom(above: String): Boolean = startsWith("$above/") && !isScannedWith(above)

private val PRIVATE = Regex("/Android/(data|obb)/")
