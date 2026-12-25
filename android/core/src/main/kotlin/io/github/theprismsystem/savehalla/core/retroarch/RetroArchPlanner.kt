package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.sync.FileTooLarge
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

    /**
     * The games grouped by core and folders; [noCore] holds those without a core SaveHalla can use, and
     * [leftOut] says why for those that playing them won't help.
     */
    data class Groups(
        val groups: List<CoreGroup>,
        val noCore: Set<String>,
        val leftOut: Map<String, LeftOut> = emptyMap(),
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
        val appData = PathTemplate.resolve(APP_DATA, pkg)
        val config = RetroArchConfig.parse(text, root, appData)
        if (serverUrl != null && config.cloudSync?.coversRomm(serverUrl) == true) return CorePlan.SyncsItself
        val (cores, historyRead) = cores(config)
        val leftOut = mutableMapOf<String, LeftOut>()
        val libraries = HashMap<String, String?>()
        val overrides = Overrides(config.overridesDir)
        val placed =
            games.mapNotNull { game ->
                val core = cores[game.path]
                if (core == null) {
                    if (!historyRead) leftOut[game.path] = LeftOut.HISTORY_UNREADABLE
                    return@mapNotNull null
                }
                val library =
                    libraries.getOrPut(core) {
                        access.readText("${config.infoDir}/${core}_libretro.info")?.let(RetroArchHistory::libraryName)
                    }
                if (library == null) {
                    leftOut[game.path] = LeftOut.NO_CORE_INFO
                    return@mapNotNull null
                }
                val own = overrides.texts(library, game.path)
                val used = if (own.isEmpty()) config else RetroArchConfig.parse(listOf(text) + own, root, appData)
                game.path to
                    Placement(
                        core,
                        used.saves.folderFor(game.path, library),
                        used.states.folderFor(game.path, library),
                    )
            }
        val groups =
            placed.groupBy({ it.second }, { it.first }).map { (place, paths) -> place.group(definition, paths.toSet()) }
        return CorePlan.Groups(groups, games.map { it.path }.toSet() - placed.map { it.first }.toSet(), leftOut)
    }

    /** Each game's core, and whether the history could be read; a playlist that can't be is passed over. */
    private suspend fun cores(config: RetroArchConfig): Pair<Map<String, String>, Boolean> {
        val history = coresIn(config.historyFile)
        val playlists =
            access
                .walk(config.playlistDir, 1)
                ?.entries
                .orEmpty()
                .filter { !it.isDirectory && it.path.endsWith(PLAYLIST) }
                .sortedBy { it.path }
                .mapNotNull { coresIn("${config.playlistDir}/${it.path}") }
        return RetroArchHistory.merge(history.orEmpty(), playlists) to (history != null)
    }

    /** The cores one playlist names, none for a missing one, or null when it can't be read. */
    private suspend fun coresIn(path: String): Map<String, String>? =
        try {
            access.readText(path).let { if (it == null) emptyMap() else RetroArchHistory.cores(it) }
        } catch (_: FileTooLarge) {
            null
        }

    /**
     * RetroArch's override files in [dir]: `<core>/<core>.cfg`, `<core>/<content folder>.cfg` and
     * `<core>/<game>.cfg`, loaded in that order (configuration.c, config_load_override). Each core's
     * folder is listed once, and only the files in it are read.
     */
    private inner class Overrides(
        private val dir: String,
    ) {
        private val listed = HashMap<String, Set<String>>()
        private val read = HashMap<String, String?>()

        suspend fun texts(
            library: String,
            content: String,
        ): List<String> {
            val names =
                listed.getOrPut(library) {
                    access
                        .walk(
                            "$dir/$library",
                            1,
                        )?.entries
                        .orEmpty()
                        .filter { !it.isDirectory }
                        .map { it.path }
                        .toSet()
                }
            val folder = content.substringBeforeLast('/').substringAfterLast('/')
            val game = content.substringAfterLast('/').substringBeforeLast('.')
            return listOf(library, folder, game)
                .map { "$it.cfg" }
                .filter { it in names }
                .mapNotNull { name -> read.getOrPut("$library/$name") { access.readText("$dir/$library/$name") } }
        }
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
