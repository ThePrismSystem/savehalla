package io.github.theprismsystem.savehalla.core.filesaves

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.FileSaves
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.definitions.PrefsXml
import io.github.theprismsystem.savehalla.core.definitions.SavePlace
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.CorePlan
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.readSettings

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
    )

    /** The player's profile as the folder and the end of the settings' names that it adds to a path. */
    private class Profile(
        val folder: String,
        val settings: String,
    )

    /** The games grouped by save folder. Throws when the chosen folder is one SaveHalla can't reach. */
    suspend fun plan(games: List<LocalGame>): CorePlan.Groups {
        val profile = profile()
        val prefs = PrefsXml(access.readSettings(path(saves.file, profile)))
        val chosen = prefs.text(saves.folderKey)
        val wanted = prefs.value(saves.placeKey)?.let(saves.places::get) ?: SavePlace.BESIDE_GAME
        val place = if (wanted == SavePlace.CHOSEN && chosen == null) saves.unchosen else wanted
        val shared = chosen?.takeIf { place == SavePlace.CHOSEN }?.let { DocumentTree.settingPath(it)?.trimEnd('/') }
        val app = path(saves.appFolder, profile)
        val library = saves.searchDirsKey?.let { key -> prefs.texts(key).map { DocumentTree.toPath(it)?.trimEnd('/') } }
        val layouts = layouts(prefs, profile, games)
        val waiting = if (saves.movesOut && place != SavePlace.APP) namesIn(app) else emptySet()
        val withSaves = statesWithSaves(prefs, place)
        val groups =
            games
                .groupBy { game ->
                    val own =
                        when (place) {
                            SavePlace.BESIDE_GAME -> folderOf(game.path, library)
                            SavePlace.CHOSEN -> shared
                            SavePlace.APP -> null
                        }?.plus(profile.folder)
                    val layout = layouts(game)
                    val name = stemOf(game) + ENDINGS[layout]
                    val inApp = own == null || (name in waiting && !access.exists("$own/$name"))
                    Folder(if (inApp) app else own, inApp, layout)
                }.map { (folder, held) -> group(folder, held, withSaves) }
        return CorePlan.Groups(groups, emptySet())
    }

    private fun group(
        folder: Folder,
        games: List<LocalGame>,
        statesWithSaves: Boolean,
    ): CoreGroup {
        val name = folder.path.substringAfterLast('/')
        val stateFolder = saves.appStates?.takeIf { folder.isApps } ?: name
        val states = if (statesWithSaves) definition.states.map { it.copy(folder = stateFolder) } else emptyList()
        return CoreGroup(
            definition.copy(layout = folder.layout, states = states),
            folder.path.substringBeforeLast('/'),
            name,
            games.map { it.path }.toSet(),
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
    ): (LocalGame) -> String {
        val other = saves.otherLayout ?: return { definition.layout }
        val all = prefs.flag(other.key, false)
        val own = other.perGame
        val folder = own?.let { path(it.folder, profile) }
        val there = folder?.let { namesIn(it) }.orEmpty()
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
        val name = from?.let { PrefsXml(access.readSettings(PathTemplate.resolve(it.file, pkg))).value(it.key) }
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

    private suspend fun namesIn(folder: String): Set<String> =
        access
            .walk(folder, 1)
            ?.entries
            .orEmpty()
            .map { it.path }
            .toSet()

    private fun stemOf(game: LocalGame) = game.path.substringAfterLast('/').substringBeforeLast('.')

    /** The game's own folder when the [library] covers it, or may: a folder there SaveHalla can't place is null. */
    private fun folderOf(
        game: String,
        library: List<String?>?,
    ): String? =
        game.substringBeforeLast('/').takeIf {
            library == null || library.any { folder -> folder == null || game.startsWith("$folder/") }
        }

    private companion object {
        const val SAVE_DIR = "save_dir"
        const val ROM_DIR = "rom_dir"

        /** The ending of a save's name in sigil's layouts that [FileSaves] can have. */
        val ENDINGS = mapOf("melonds" to ".sav", "desmume" to ".dsv", "libretro" to ".srm")
    }
}
