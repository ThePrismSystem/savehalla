package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess

/**
 * One core's games, synced as an emulator of their own: [definition] has the core as its layout and
 * the group's state folder, and [root] holds both that folder and [saveFolder], where sigil reads saves.
 */
data class CoreGroup(
    val definition: EmulatorDefinition,
    val root: String,
    val saveFolder: String,
    val paths: Set<String>,
)

sealed interface CorePlan {
    /** RetroArch's own sync sends saves and states to this RomM server. */
    data object SyncsItself : CorePlan

    /** The games grouped by core and folders; [noCore] holds those no history or playlist gives a core. */
    data class Groups(
        val groups: List<CoreGroup>,
        val noCore: Set<String>,
    ) : CorePlan
}

/** Reads RetroArch's config, history, playlists and core info through the helper and places each game. */
class RetroArchPlanner(
    private val access: SaveRootAccess,
) {
    suspend fun plan(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        serverUrl: String?,
        games: List<LocalGame>,
    ): CorePlan {
        val text = access.readText("$root/$CONFIG").orEmpty()
        val config = RetroArchConfig.parse(text, root, PathTemplate.resolve(APP_DATA, pkg))
        if (serverUrl != null && config.cloudSync?.coversRomm(serverUrl) == true) return CorePlan.SyncsItself
        val cores = cores(config)
        val libraries = HashMap<String, String?>()
        val placed =
            games.mapNotNull { game ->
                val core = cores[game.path] ?: return@mapNotNull null
                val library =
                    libraries.getOrPut(core) {
                        access.readText("${config.infoDir}/${core}_libretro.info")?.let(RetroArchHistory::libraryName)
                    } ?: return@mapNotNull null
                game.path to
                    Placement(
                        core,
                        config.saves.folderFor(game.path, library),
                        config.states.folderFor(game.path, library),
                    )
            }
        val groups =
            placed.groupBy({ it.second }, { it.first }).map { (place, paths) -> place.group(definition, paths.toSet()) }
        return CorePlan.Groups(groups, games.map { it.path }.toSet() - placed.map { it.first }.toSet())
    }

    private suspend fun cores(config: RetroArchConfig): Map<String, String> {
        val history = access.readText("${config.historyDir}/$HISTORY")?.let(RetroArchHistory::cores).orEmpty()
        val playlists =
            access
                .walk(config.playlistDir, 1)
                .orEmpty()
                .filter { !it.isDirectory && it.path.endsWith(PLAYLIST) }
                .sortedBy { it.path }
                .mapNotNull { access.readText("${config.playlistDir}/${it.path}")?.let(RetroArchHistory::cores) }
        return RetroArchHistory.merge(history, playlists)
    }

    private data class Placement(
        val core: String,
        val saves: String,
        val states: String,
    ) {
        /** Both folders sit below the group's root, so neither is the root itself. */
        fun group(
            definition: EmulatorDefinition,
            paths: Set<String>,
        ): CoreGroup {
            val shared =
                saves
                    .split('/')
                    .zip(states.split('/'))
                    .takeWhile { (a, b) -> a == b }
                    .map { it.first }
            val root =
                shared.joinToString("/").let {
                    if (it == saves ||
                        it == states
                    ) {
                        it.substringBeforeLast('/')
                    } else {
                        it
                    }
                }
            val saveFolder = saves.removePrefix("$root/")
            val stateFolder = states.removePrefix("$root/")
            val core = definition.copy(layout = core, states = definition.states.map { it.copy(folder = stateFolder) })
            return CoreGroup(core, root, saveFolder, paths)
        }
    }

    private companion object {
        const val CONFIG = "retroarch.cfg"
        const val HISTORY = "content_history.lpl"
        const val PLAYLIST = ".lpl"
        const val APP_DATA = "{app_data}"
    }
}

/** RetroArch names saves after the game's file, so a game sigil can't identify goes by that name. */
fun GameTarget.withStemIdentity(platform: String): GameTarget {
    val stem = stemOf(contentPath)
    return if (game.identity !=
        null
    ) {
        this
    } else {
        copy(game = game.copy(identity = GameIdentity(platform, stem, stem, stem, 0)))
    }
}

/** The run with sigil reading saves from [folder] below the save root, and the listing relative to it. */
fun EmulatorRun.inFolder(folder: String): EmulatorRun =
    copy(
        listing =
            listing
                .filter {
                    it.startsWith("$folder/")
                }.map { it.removePrefix("$folder/") },
        sigilRoot = "$saveRoot/$folder",
    )
