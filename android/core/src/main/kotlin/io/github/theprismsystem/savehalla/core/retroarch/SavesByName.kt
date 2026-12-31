package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.SaveClaims
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess

/**
 * A save or state last changed at [mtimeMs]. RetroArch names the folder of each after the core, unless the
 * player turned that off, when [coreFolder] is null. It is empty for a file outside those folders.
 */
internal data class SavedFile(
    val mtimeMs: Long,
    val coreFolder: String?,
)

/** Finds files named after games among RetroArch's saves and states. Each folder is listed once. */
internal class SavesByName(
    private val access: SaveRootAccess,
    private val config: RetroArchConfig,
) {
    private val listed = HashMap<String, List<FileEntry>>()

    private suspend fun filesIn(folder: String): List<FileEntry> =
        listed.getOrPut(folder) {
            access
                .walk(folder, SORTED_DEPTH)
                ?.entries
                .orEmpty()
                .filter { !it.isDirectory && SaveClaims.hasSaveName(it.path) }
        }

    /** The files of each of [games] that has any, by its path, newest first. */
    suspend fun of(games: List<LocalGame>): Map<String, List<SavedFile>> {
        val own = games.map { it.path.substringBeforeLast('/') }
        val byName = HashMap<String, MutableList<SavedFile>>()
        listOf(config.saves, config.states).forEach { sorting ->
            val folders = sorting.folder?.takeUnless { sorting.inContentDir }?.let(::listOf) ?: own
            folders.distinct().flatMap { filesIn(it) }.forEach { file ->
                val parent = file.path.substringBeforeLast('/', "").substringAfterLast('/')
                val found = SavedFile(file.mtimeMs, parent.takeIf { sorting.byCore })
                SaveClaims.stemsIn(file.path).forEach { byName.getOrPut(it) { mutableListOf() } += found }
            }
        }
        return games
            .associate { it.path to byName[stemOf(it.path)].orEmpty().sortedByDescending { file -> file.mtimeMs } }
            .filterValues { it.isNotEmpty() }
    }

    private companion object {
        /** `<content folder>/<core>/<file>`, as far as RetroArch sorts saves. */
        const val SORTED_DEPTH = 3
    }
}
