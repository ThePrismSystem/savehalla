package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.SaveClaims
import io.github.theprismsystem.savehalla.core.backup.UnknownNames
import io.github.theprismsystem.savehalla.core.backup.UnknownSaves
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.entriesIn

/**
 * A save or state last changed at [mtimeMs]. RetroArch names the folder of each after the core, unless the
 * player turned that off, when [coreFolder] is null. It is empty for a file outside those folders. [name] is the
 * game's in the name of the file.
 */
internal data class SavedFile(
    val mtimeMs: Long,
    val coreFolder: String?,
    val name: String,
)

/** Finds files named after games among RetroArch's saves and states. Each folder is listed once. */
internal class SavesByName(
    private val access: SaveRootAccess,
    val config: RetroArchConfig,
) {
    private val listed = HashMap<String, List<FileEntry>>()

    private suspend fun filesIn(folder: String): List<FileEntry> =
        listed.getOrPut(folder) {
            access
                .entriesIn(folder, SORTED_DEPTH)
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
                SaveClaims.stemsIn(file.path).forEach { name ->
                    val found = SavedFile(file.mtimeMs, parent.takeIf { sorting.byCore }, name)
                    byName.getOrPut(name) { mutableListOf() } += found
                }
            }
        }
        return games
            .associate { game ->
                game.path to namesOf(game).flatMap { byName[it].orEmpty() }.sortedByDescending { it.mtimeMs }
            }.filterValues { it.isNotEmpty() }
    }

    /** Whether there is a save state with the name of the game [of]. */
    suspend fun hasState(of: Placed): Boolean =
        filesIn(of.place.states).any { stemOf(of.content) in SaveClaims.stemsIn(it.path) }

    /**
     * The names of the saves that none of [games] has, and no file in an archive, as [placed] tells, with those of
     * [others] apart. Only in a folder of RetroArch's own: beside the games, other files look like saves.
     */
    suspend fun unknown(
        games: List<LocalGame>,
        placed: List<Placed>,
        others: OtherSystems,
    ): UnknownNames {
        val folder = config.saves.folder?.takeUnless { config.saves.inContentDir } ?: return UnknownNames()
        val known = (games.flatMap(::namesOf) + placed.map { stemOf(it.content) }).toSet()
        val folders = if (config.saves.byCore) others.folders() else emptySet()
        val names = others.names()
        val (theirs, rest) =
            filesIn(folder).partition { it.path.substringBeforeLast('/', "").substringAfterLast('/') in folders }
        val (played, missing) = UnknownSaves.withoutGame(rest, known).partition { it.lowercase() in names }
        return UnknownNames(missing, (UnknownSaves.withoutGame(theirs, emptySet()) + played).distinct().sorted())
    }

    private companion object {
        /** `<content folder>/<core>/<file>`, as far as RetroArch sorts saves. */
        const val SORTED_DEPTH = 3
    }
}

/** What the saves of [game] can be called: its file, or the one in it when that is an archive. */
internal fun namesOf(game: LocalGame): List<String> =
    listOfNotNull(game.path, game.inside?.ifEmpty { null }).map(::stemOf).distinct()
