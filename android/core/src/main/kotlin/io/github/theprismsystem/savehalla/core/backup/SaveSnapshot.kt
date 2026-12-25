package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry

/**
 * An emulator's save root at one moment, keyed by path relative to the root. [truncated] when the
 * walk stopped short, so a save may be missing from [entries]. [emptyFolders] are the folders known
 * to hold nothing, which some games keep in their saves and call a save corrupted without.
 */
data class SaveSnapshot(
    val entries: Map<String, FileEntry>,
    val truncated: Boolean = false,
    val emptyFolders: Set<String> = emptySet(),
) {
    /** What sigil is told is in the save root: the files, and the empty folders ending in "/". */
    val listing: List<String> get() = files + emptyFolders.sorted().map { "$it/" }

    /** The paths that are files, not folders, sorted. */
    val files: List<String>
        get() = entries.filterValues { !it.isDirectory }.keys.sorted()

    /** Paths added, removed, or with another size, time or kind since [other]. */
    fun changedSince(other: SaveSnapshot): Set<String> =
        (entries.keys + other.entries.keys).filterTo(LinkedHashSet()) { differs(entries[it], other.entries[it]) }

    companion object {
        fun differs(
            a: FileEntry?,
            b: FileEntry?,
        ): Boolean =
            a?.let { Triple(it.isDirectory, it.size, it.mtimeMs) } !=
                b?.let { Triple(it.isDirectory, it.size, it.mtimeMs) }
    }
}
