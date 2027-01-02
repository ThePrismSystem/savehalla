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
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.entriesIn

/**
 * One core's games, synced as an emulator of their own: [definition] has the core as its layout and
 * the group's state folder, and [root] holds both that folder and [saveFolder], where sigil reads saves.
 */
data class CoreGroup(
    val definition: EmulatorDefinition,
    val root: String,
    /** The folder below [root] with saves named after the games' files. Null for saves where the layout has them. */
    val saveFolder: String?,
    val paths: Set<String>,
    /** The core's options that change which files it saves to. */
    val options: Map<String, String> = emptyMap(),
    /** The games whose saves are named after another file, such as the one in a zip, by path. */
    val contents: Map<String, String> = emptyMap(),
    /** RetroArch uses this folder for states only while it can't use the one set, so what is there may be old. */
    val standsIn: Boolean = false,
    /** Folders below [root] that the app has in another place. */
    val redirects: Redirects = Redirects(emptyMap()),
) {
    /** This group with its states left alone. */
    fun withoutStates() = copy(definition = definition.copy(states = emptyList()))
}

sealed interface CorePlan {
    /** RetroArch's own sync sends saves and states to this RomM server. */
    data object SyncsItself : CorePlan

    /**
     * The games grouped by core and folders. [noCore] holds those without a core SaveHalla can use,
     * and [leftOut] says why for those that playing them won't help. [waiting] are those of
     * [noCore] with a save under RetroArch's folders, when the planner looks for them.
     */
    data class Groups(
        val groups: List<CoreGroup>,
        val noCore: Set<String>,
        val leftOut: Map<String, LeftOut> = emptyMap(),
        /** The cores to choose from for those of [noCore] that wait for the player to tell. */
        val questions: Map<String, List<CoreChoice>> = emptyMap(),
        val waiting: Set<String> = emptySet(),
        /** The folders set for saves and states that RetroArch can't use, by the default one it uses for each. */
        val unusable: Map<String, String> = emptyMap(),
        /** The SD cards that hold saves or states and aren't in. What is on them doesn't sync. */
        val missingCards: Set<String> = emptySet(),
        /** The games in RetroArch's history, the last played first. */
        val played: List<String> = emptyList(),
        /** The games, by path, that have one save file between them, since their files have one name. */
        val sharedNames: List<Set<String>> = emptyList(),
        /** The names of games with save states that belong to more than one. Those states don't sync. */
        val sharedStates: Set<String> = emptySet(),
        /** The names of the saves that no game in the library has, when the planner looks for them. */
        val withoutGame: List<String> = emptyList(),
    ) : CorePlan
}

/** Reads RetroArch's config, history, playlists and core info through the helper and places each game. */
class RetroArchPlanner(
    private val access: SaveRootAccess,
    private val findWaiting: Boolean = false,
    private val answers: CoreAnswers = CoreAnswers(),
) {
    suspend fun plan(
        definition: EmulatorDefinition,
        pkg: String,
        root: String,
        serverUrl: String?,
        games: List<LocalGame>,
    ): CorePlan {
        val text = access.configText("$root/$CONFIG").orEmpty()
        val appData = PathTemplate.resolve(APP_DATA, pkg)
        // RetroArch's default folders are on shared storage once it may write there.
        val shared = "${PathTemplate.SHARED}/$HOME"
        val home = if (access.exists(shared)) shared else root
        val folders = SetFolders(access, pkg)

        suspend fun parse(own: List<String>): RetroArchConfig {
            val texts = listOf(text) + own
            val unusable = folders.unusableIn(texts)
            return RetroArchConfig.parse(texts, root, appData, home, unusable).also { folders.note(texts, it) }
        }
        val config = parse(emptyList())
        if (serverUrl != null && config.cloudSync?.coversRomm(serverUrl) == true) return CorePlan.SyncsItself
        val history = coresIn(config.historyFiles.firstOrNull { access.exists(it) } ?: config.historyFiles.last())
        val saves = SavesByName(access, config)
        val libraries = Libraries(access, config.infoDir)
        val named = cores(config, history.orEmpty())
        val listed = named - elsewhere(games.filter { it.path !in history.orEmpty() }, named, pkg, saves, libraries)
        val guesses = guessed(games, listed, pkg, saves, answers.takeIf { history != null } ?: CoreAnswers())
        val cores = listed + guesses.known()
        val placer = Placer(access, config, libraries, ::parse)
        val placed = games.mapNotNull { game -> cores[game.path]?.let { placer.place(game.path, it) } }
        val sharing = SharedNames(placed + strangers(placed, listed).mapNotNull { placer.place(it.key, it.value) })
        val noCore = games.map { it.path }.toSet() - placed.map { it.game }.toSet()
        return CorePlan.Groups(
            groupsOf(placed, sharing.states, definition, folders),
            noCore,
            guesses.filterValues { it == CoreGuess.OtherFolder }.mapValues { LeftOut.NO_CORE_FOLDER } +
                reasons(noCore, cores.keys, history == null),
            // The history says which core it is, once it can be read.
            questions = if (history == null) emptyMap() else guesses.questions(),
            waiting = if (findWaiting) saves.of(games.filter { it.path in noCore }).keys else emptySet(),
            unusable = folders.notes,
            missingCards = folders.missingCards,
            played = history.orEmpty().keys.toList(),
            sharedNames = sharing.saves,
            sharedStates = placed.filter { it.game in sharing.states && saves.hasState(it) }.names(),
            withoutGame = if (findWaiting) saves.withoutGame(games, placed) else emptyList(),
        )
    }

    /** Why the games in [noCore] have no folder, for those where more is known than that. */
    private fun reasons(
        noCore: Set<String>,
        withCore: Set<String>,
        isHistoryUnread: Boolean,
    ): Map<String, LeftOut> {
        val (found, unknown) = noCore.partition { it in withCore }
        return found.associateWith { LeftOut.NO_CORE_INFO } +
            unknown.filter { isHistoryUnread }.associateWith { LeftOut.HISTORY_UNREADABLE }
    }

    /**
     * The [games] that [named] has only a playlist's core for, while their save is in the folder of another core. The
     * player can have used that one before the history began, and the playlist's core doesn't read the save.
     */
    private suspend fun elsewhere(
        games: List<LocalGame>,
        named: Map<String, PlayedWith>,
        pkg: String,
        saves: SavesByName,
        libraries: Libraries,
    ): Set<String> =
        saves
            .of(games.filter { it.path in named && (findWaiting || pkg in it.savedIn) })
            .filter { (path, files) ->
                val library = libraries.nameOf(named.getValue(path).core)
                library != null && files.all { !it.coreFolder.isNullOrEmpty() && it.coreFolder != library }
            }.keys

    /** The games in [listed] named as one of [placed] that the library doesn't have. An old entry has no file. */
    private suspend fun strangers(
        placed: List<Placed>,
        listed: Map<String, PlayedWith>,
    ): List<Map.Entry<String, PlayedWith>> {
        val known = placed.map { it.game }.toSet()
        val names = placed.names().map { it.lowercase() }.toSet()
        return listed.entries.filter { (path, played) ->
            path !in known &&
                stemOf(played.contentOf(path)).lowercase() in names &&
                path.startsWith("/") &&
                access.exists(path)
        }
    }

    private fun List<Placed>.names(): Set<String> = map { stemOf(it.content) }.toSet()

    /**
     * [placed] by where their saves and states are, without what is on an SD card that isn't in, and without the
     * states of the games at the paths [sharingStates].
     */
    private suspend fun groupsOf(
        placed: List<Placed>,
        sharingStates: Set<String>,
        definition: EmulatorDefinition,
        folders: SetFolders,
    ): List<CoreGroup> =
        placed.groupBy { it.place to (it.game in sharingStates) }.mapNotNull { (key, them) ->
            val (place, sharesStates) = key
            if (folders.isOnMissingCard(place.saves)) return@mapNotNull null
            val renamed = them.filter { it.content != it.game }.associate { it.game to it.content }
            val group = place.group(definition, them.map { it.game }.toSet(), renamed, folders.standIns)
            if (folders.isOnMissingCard(place.states) || sharesStates) group.withoutStates() else group
        }

    /**
     * What their saves and the installed cores tell of the cores of the [all] games that aren't [listed]. A launch
     * check, which has to be quick, only asks for the games the last sync found a save of.
     */
    private suspend fun guessed(
        all: List<LocalGame>,
        listed: Map<String, PlayedWith>,
        pkg: String,
        saves: SavesByName,
        answers: CoreAnswers,
    ): Map<String, CoreGuess> {
        val games = all.filter { it.path !in listed }
        val namesakes = Namesakes(all, listed, saves.config)
        val known = { game: LocalGame -> pkg in game.savedIn }
        val files = saves.of(if (findWaiting) games else games.filter(known))
        val installed = InstalledCores(access, saves.config)
        return games
            .filter { it.path in files || known(it) }
            .mapNotNull { game ->
                installed
                    .coreOf(game, files[game.path].orEmpty(), answers) { namesakes.couldOwn(game, it) }
                    ?.let { namesakes.settle(game, it) }
                    ?.namedAs(game, files[game.path].orEmpty())
                    ?.let { game.path to it }
            }.toMap()
    }

    /** Each game's core, by the [history] first. A playlist that can't be read is passed over. */
    private suspend fun cores(
        config: RetroArchConfig,
        history: Map<String, PlayedWith>,
    ): Map<String, PlayedWith> {
        val playlists =
            access
                .entriesIn(config.playlistDir)
                .filter { !it.isDirectory && it.path.endsWith(PLAYLIST) }
                .sortedBy { it.path }
                .mapNotNull { coresIn("${config.playlistDir}/${it.path}") }
        return RetroArchHistory.merge(history, playlists)
    }

    /** The cores one playlist names, none for a missing one, or null when it can't be read. */
    private suspend fun coresIn(path: String): Map<String, PlayedWith>? =
        try {
            access.readText(path).let { if (it == null) emptyMap() else RetroArchHistory.cores(it) }
        } catch (_: FileTooLarge) {
            null
        }

    private companion object {
        const val CONFIG = "retroarch.cfg"

        const val PLAYLIST = ".lpl"
        const val APP_DATA = "{app_data}"
        const val HOME = "RetroArch"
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
