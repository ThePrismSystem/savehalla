package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.FileSaves
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.PrefsXml
import io.github.theprismsystem.savehalla.core.definitions.SaveName
import io.github.theprismsystem.savehalla.core.definitions.SavePlace
import io.github.theprismsystem.savehalla.core.definitions.SaveSearch
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.entriesIn
import io.github.theprismsystem.savehalla.core.sync.missingCard
import io.github.theprismsystem.savehalla.core.sync.readSettings
import io.github.theprismsystem.savehalla.core.sync.requireChosen

/**
 * Places the saves that an emulator names after each game's file, as its [FileSaves] and the player's settings say:
 * beside the game, in a folder the player chose, or in the app's own.
 */
class FileSavePlanner(
    private val access: SaveRootAccess,
    private val definition: EmulatorDefinition,
    private val pkg: String,
) {
    private val saves = checkNotNull(definition.fileSaves)

    /** A save folder, and whether it is the app's own. */
    private data class Folder(
        val path: String,
        val isApps: Boolean,
        val layout: String,
        /** The folder of the core's states, where each core has its own. */
        val coreStates: String?,
    )

    /** The player's profile as the folder and the end of the settings' names that it adds to a path. */
    private class Profile(
        val folder: String,
        val settings: String,
    )

    /**
     * The games of [all] grouped by save folder, for an emulator with the save root [root]. Throws when the chosen
     * folder is one SaveHalla can't reach.
     */
    suspend fun plan(
        all: List<LocalGame>,
        root: String? = null,
    ): CorePlan.Groups {
        val unplaced =
            all
                .mapNotNull { game ->
                    when {
                        saves.name == SaveName.N64_HASH && game.n64 == null -> game.path to LeftOut.NO_ID
                        !saves.archives && isArchive(game) -> game.path to LeftOut.ARCHIVE
                        else -> null
                    }
                }.toMap()
        val games = all.filter { it.path !in unplaced }
        val plan = saves.search?.let { searched(games, it, root) } ?: placed(games)
        return plan.copy(leftOut = plan.leftOut + unplaced, sharedNames = plan.groups.sharedNames())
    }

    private suspend fun searched(
        games: List<LocalGame>,
        search: SaveSearch,
        root: String?,
    ): CorePlan.Groups {
        val prefs = PrefsXml(saves.file?.let { access.readSettings(it, pkg) })
        val app = PathTemplate.resolve(saves.appFolder, pkg, root = root)
        val folders = SearchedFolders(access, saves, search, prefs, app)
        // The console of a disc image isn't known until it was opened. Those consoles have no saves named after files.
        val places = games.filter { it.platform in saves.cores }.groupBy { folders.placeOf(it) }
        val groups =
            places.mapNotNull { (place, held) ->
                place?.let { group(Folder(it.first, false, it.second, null), held, false) }
            }
        val leftOut = places[null].orEmpty().associate { it.path to LeftOut.NO_CARD }
        return CorePlan.Groups(groups, emptySet(), leftOut, waiting = leftOut.keys)
    }

    private suspend fun placed(games: List<LocalGame>): CorePlan.Groups {
        val profile = profile()
        val prefs = PrefsXml(saves.file?.let { access.readSettings(path(it, profile)) })
        val chosen = saves.folderKey?.let(prefs::text)
        val place = saves.placeOf(prefs, chosen)
        val app = path(saves.appFolder, profile)
        val inApp = if (looksInApp) timesIn(app) else emptyMap()
        val layouts = layouts(prefs, profile, games, inApp)
        val ownFolder = folders(prefs, place, chosen) ?: return CorePlan.Groups(emptyList(), emptySet())
        val away = games.groupBy { ownFolder(it) }.filterKeys { it != null && access.missingCard(it) != null }.values
        val onCard = away.flatten().associate { it.path to LeftOut.NO_CARD }
        val outOfStep =
            saves.workingCopies?.takeIf { place == SavePlace.CHOSEN && chosen != null }?.let { copies ->
                val saveOf = games.associate { it.path to "${ownFolder(it)}/${stemOf(it)}${endingOf(layouts(it))}" }
                CopiesInStep(access, copies, pkg).leftOut(prefs, chosen.orEmpty(), saveOf, app, inApp)
            } ?: emptyMap()
        val leftOut = onCard + outOfStep
        val groups =
            games
                .filter { it.path !in leftOut }
                .groupBy { game ->
                    val own = ownFolder(game)?.plus(profile.folder)
                    val layout = layouts(game)
                    val name = stemOf(game) + endingOf(layout)
                    val waits = saves.movesOut && name in inApp && !access.exists("$own/$name")
                    val states = saves.cores[game.platform]?.states
                    if (own == null || waits) Folder(app, true, layout, states) else Folder(own, false, layout, states)
                }.map { (folder, held) -> group(folder, held, statesWithSaves(prefs, place)) }
        return CorePlan.Groups(groups, emptySet(), leftOut, waiting = leftOut.keys)
    }

    /** Whether the files in the app's folder tell where a game's save is, or which one it is. */
    private val looksInApp =
        saves.movesOut || saves.workingCopies != null || saves.cores.any { it.value.orNewer.isNotEmpty() }

    /** The folder of each game's save in [place], null for the app's own. Null when the chosen folder is no path. */
    private suspend fun folders(
        prefs: PrefsXml,
        place: SavePlace,
        chosen: String?,
    ): ((LocalGame) -> String?)? =
        when (place) {
            SavePlace.APP -> { _ -> null }
            SavePlace.CHOSEN -> {
                val folder = chosen?.let { DocumentTree.settingPath(it)?.trimEnd('/') } ?: return null
                access.requireChosen(definition, folder)
                val saveFolder = listOfNotNull(folder, saves.chosenSubfolder).joinToString("/");
                { _ -> saveFolder }
            }
            SavePlace.BESIDE_GAME -> {
                val library =
                    saves.searchDirsKey?.let { key -> prefs.texts(key).map { DocumentTree.toPath(it)?.trimEnd('/') } };
                { game -> folderOf(game.path, library) }
            }
        }

    private fun group(
        folder: Folder,
        games: List<LocalGame>,
        statesWithSaves: Boolean,
    ): CoreGroup {
        val name = folder.path.substringAfterLast('/')
        val stateFolder =
            if (saves.cores.isEmpty()) {
                saves.appStates?.takeIf {
                    folder.isApps
                } ?: name
            } else {
                folder.coreStates
            }
        val states =
            definition.states.mapNotNull { rule ->
                stateFolder?.takeIf { statesWithSaves }?.let { rule.copy(folder = it) }
            }
        return CoreGroup(
            definition.copy(layout = folder.layout, states = states),
            folder.path.substringBeforeLast('/'),
            name,
            games.map { it.path }.toSet(),
            contents =
                if (saves.name == SaveName.N64_HASH) {
                    games.associate { it.path to "${folder.path}/${it.n64?.saveName}.z64" }
                } else {
                    emptyMap()
                },
        )
    }

    private fun statesWithSaves(
        prefs: PrefsXml,
        place: SavePlace,
    ): Boolean {
        val location = (saves.stateLocationKey?.let(prefs::text) ?: SAVE_DIR).lowercase()
        return location == SAVE_DIR || (location == ROM_DIR && place == SavePlace.BESIDE_GAME)
    }

    /** The layout of each game's save, by the settings and by the game's own where it has some. */
    private suspend fun layouts(
        prefs: PrefsXml,
        profile: Profile,
        games: List<LocalGame>,
        inAppFolder: Map<String, Long>,
    ): (LocalGame) -> String {
        val other =
            saves.otherLayout ?: return PlayedCores(access, definition) { path(it, profile) }.layouts(inAppFolder)
        val all = prefs.flag(other.key, false)
        val own = other.perGame
        val folder = own?.let { path(it.folder, profile) }
        val there = folder?.let { timesIn(it) }.orEmpty()
        val perGame =
            games
                .mapNotNull { game ->
                    val name = own?.let { path(it.name, profile).replace("{game}", "${stemOf(game).hashCode()}") }
                    val set = name?.takeIf { it in there }?.let { PrefsXml(access.readSettings("$folder/$it")) }
                    set?.takeIf { it.flag(own.onKey, false) }?.let { game.path to it.flag(other.key, all) }
                }.toMap()
        return { game -> if (perGame[game.path] ?: all) other.layout else definition.layout }
    }

    private suspend fun profile(): Profile {
        val from = saves.profile
        val name = from?.let { PrefsXml(access.readSettings(it.file, pkg)).value(it.key) }
        if (name == null || name == from.first) return Profile("", "")
        return Profile("/${from.folder}${name.hashCode()}", "${from.settings}${name.hashCode()}")
    }

    private fun path(
        template: String,
        profile: Profile,
    ) = PathTemplate
        .resolve(template, pkg)
        .replace("{profile}", profile.folder)
        .replace("{settings}", profile.settings)

    /** When each file in [folder] was last changed, without the empty ones. */
    private suspend fun timesIn(folder: String): Map<String, Long> =
        access
            .entriesIn(folder)
            .filter { it.size > 0 }
            .associate { it.path to it.mtimeMs }

    private companion object {
        const val SAVE_DIR = "save_dir"
        const val ROM_DIR = "rom_dir"
    }
}

private fun FileSaves.placeOf(
    prefs: PrefsXml,
    chosen: String?,
): SavePlace {
    val wanted = placeKey?.let(prefs::value)?.let(places::get) ?: place
    return if (wanted == SavePlace.CHOSEN && chosen == null) unchosen else wanted
}

private fun isArchive(game: LocalGame) = game.path.substringAfterLast('.').lowercase() in setOf("zip", "7z")

internal fun stemOf(game: LocalGame) = stemOf(game.path)

/** The game's own folder when the [library] covers it, or may: a folder there SaveHalla can't place is null. */
private fun folderOf(
    game: String,
    library: List<String?>?,
): String? =
    game.substringBeforeLast('/').takeIf {
        library == null || library.any { folder -> folder == null || game.startsWith("$folder/") }
    }

/** The games, by path, of each save file that is the one of more than one. */
private fun List<CoreGroup>.sharedNames(): List<Set<String>> =
    flatMap { group -> group.paths.map { group to it } }
        .groupBy { (group, path) ->
            val name = stemOf(group.contents[path] ?: path) + endingOf(group.definition.layout)
            "${group.root}/${group.saveFolder}/$name".lowercase()
        }.values
        .map { games -> games.map { it.second }.toSet() }
        .filter { it.size > 1 }

/** The ending of a save's name in one of sigil's layouts that [FileSaves] can have. */
internal fun endingOf(layout: String): String =
    when (layout) {
        "melonds", "mgba_standalone" -> ".sav"
        "desmume" -> ".dsv"
        else -> ".srm"
    }
