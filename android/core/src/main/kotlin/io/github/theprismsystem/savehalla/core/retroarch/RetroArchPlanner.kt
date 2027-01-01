package io.github.theprismsystem.savehalla.core.retroarch

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.helper.FolderGrants
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.sync.DocumentTree
import io.github.theprismsystem.savehalla.core.sync.FileTooLarge
import io.github.theprismsystem.savehalla.core.sync.Redirects
import io.github.theprismsystem.savehalla.core.sync.SaveRootAccess
import io.github.theprismsystem.savehalla.core.sync.reaches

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
        val text = access.readText("$root/$CONFIG").orEmpty()
        val appData = PathTemplate.resolve(APP_DATA, pkg)
        // RetroArch's default folders are on shared storage once it may write there.
        val shared = "${PathTemplate.SHARED}/$HOME"
        val home = if (access.exists(shared)) shared else root
        val folders = SetFolders(pkg)

        suspend fun parse(own: List<String>): RetroArchConfig {
            val texts = listOf(text) + own
            val unusable = folders.unusableIn(texts)
            return RetroArchConfig.parse(texts, root, appData, home, unusable).also { folders.note(texts, it) }
        }
        val config = parse(emptyList())
        if (serverUrl != null && config.cloudSync?.coversRomm(serverUrl) == true) return CorePlan.SyncsItself
        val history = coresIn(config.historyFile)
        val listed = cores(config, history.orEmpty())
        val saves = SavesByName(access, config)
        val guesses = guessed(games, listed, pkg, saves, answers.takeIf { history != null } ?: CoreAnswers())
        val cores = listed + guesses.known()
        val leftOut = mutableMapOf<String, LeftOut>()
        guesses.filterValues { it == CoreGuess.OtherFolder }.keys.associateWithTo(leftOut) { LeftOut.NO_CORE_FOLDER }
        val libraries = Libraries(config.infoDir)
        val files = CoreFiles(config)
        val placed =
            games.mapNotNull { game ->
                val played = cores[game.path]
                val library = played?.let { libraries.nameOf(it.core) }
                if (played == null) {
                    if (history == null) leftOut[game.path] = LeftOut.HISTORY_UNREADABLE
                    null
                } else if (library == null) {
                    leftOut[game.path] = LeftOut.NO_CORE_INFO
                    null
                } else {
                    // A game opened from a zip is named after the file in it, in the zip's folder.
                    val content = played.contentOf(game.path)
                    val own = files.overrides(library, content)
                    val used = if (own.isEmpty()) config else parse(own)
                    Placed(game.path, content, placement(played.core, library, content, used, files))
                }
            }
        val groups = groupsOf(placed, definition, folders)
        val noCore = games.map { it.path }.toSet() - placed.map { it.game }.toSet()
        val waiting = if (findWaiting) saves.of(games.filter { it.path in noCore }).keys else emptySet()
        return CorePlan.Groups(
            groups,
            noCore,
            leftOut,
            // The history says which core it is, once it can be read.
            if (history == null) emptyMap() else guesses.questions(),
            waiting,
            folders.notes,
            folders.missingCards,
            history.orEmpty().keys.toList(),
        )
    }

    /** [placed] by where their saves and states are, without what is on an SD card that isn't in. */
    private suspend fun groupsOf(
        placed: List<Placed>,
        definition: EmulatorDefinition,
        folders: SetFolders,
    ): List<CoreGroup> =
        placed.groupBy { it.place }.filterKeys { !folders.isOnMissingCard(it.saves) }.map { (place, them) ->
            val renamed = them.filter { it.content != it.game }.associate { it.game to it.content }
            val group = place.group(definition, them.map { it.game }.toSet(), renamed, folders.standIns)
            if (folders.isOnMissingCard(place.states)) group.withoutStates() else group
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
                    ?.let { game.path to it }
            }.toMap()
    }

    /** The folders the settings name for saves and states, each looked at once. */
    private inner class SetFolders(
        private val pkg: String,
    ) {
        private val usable = HashMap<String, Boolean>()
        private var granted: FolderGrants? = null
        private var asked = false

        /** The folders RetroArch can't use, by the one it uses instead of each. */
        val notes = LinkedHashMap<String, String>()

        /** The folders RetroArch uses instead of the ones it can't. */
        val standIns: Set<String> get() = notes.values.toSet()

        /** Notes which folders [config], read from [texts], has in place of those RetroArch can't use. */
        suspend fun note(
            texts: List<String>,
            config: RetroArchConfig,
        ) = texts.map(RetroArchConfig::values).forEach { set ->
            RetroArchConfig.SAVED_TO.zip(listOf(config.saves, config.states)).forEach { (key, used) ->
                val value = set[key]?.takeUnless { isUsable(it) } ?: return@forEach
                notes.getOrPut(DocumentTree.toPath(value) ?: value) { used.folder ?: BESIDE_THE_GAME }
            }
        }

        /** The SD cards the games' folders are on that aren't in. */
        val missingCards = LinkedHashSet<String>()

        /**
         * Whether [folder] is on an SD card that isn't in. What it holds is there again once the card is, and
         * what another folder has may be old.
         */
        suspend fun isOnMissingCard(folder: String): Boolean =
            cardIsMissing(folder).also { if (it) missingCards += CARD.find(folder)?.value.orEmpty() }

        private suspend fun cardIsMissing(path: String): Boolean {
            val card = CARD.find(path)?.value ?: return false
            return card !in access.cards() && !access.exists(card)
        }

        private suspend fun grants(): FolderGrants? {
            if (!asked) granted = access.grants(pkg)
            asked = true
            return granted
        }

        /** The values RetroArch ignores: it can't see a folder there (configuration.c, config_load_file). */
        suspend fun unusableIn(texts: List<String>): Set<String> =
            texts
                .flatMap { RetroArchConfig.values(it).entries }
                .filter { (key, value) -> key in RetroArchConfig.SAVED_TO && !isUsable(value) }
                .map { it.value }
                .toSet()

        private suspend fun isUsable(value: String): Boolean =
            usable.getOrPut(value) {
                val path = DocumentTree.toPath(value)
                when {
                    // The content's folder, the default one and those below the config's own aren't chosen folders.
                    value.isEmpty() || value == "default" || value.startsWith(":") || path == null -> true
                    cardIsMissing(path) -> true
                    grants()?.reaches(value) == false -> false
                    else -> access.exists(path)
                }
            }
    }

    private class Placed(
        val game: String,
        val content: String,
        val place: Placement,
    )

    private suspend fun placement(
        core: String,
        library: String,
        content: String,
        used: RetroArchConfig,
        files: CoreFiles,
    ): Placement {
        val options = files.options(library, content, used.coreOptions)
        val folder = used.saves.folderFor(content, library)
        val stem = "$folder/${content.substringAfterLast('/').substringBeforeLast('.')}"
        val older =
            CoreSaves.mayBeOlderSaturn(core, options) && access.exists("$stem.bkr") && !access.exists("$stem.srm")
        val saves =
            if (CoreSaves.inSystemFolder(core, options)) {
                "${used.systemDir ?: content.substringBeforeLast('/')}/$DREAMCAST"
            } else {
                folder
            }
        return Placement(
            core,
            saves,
            used.states.folderFor(content, library),
            if (older) options + CoreSaves.olderSaturn else options,
        )
    }

    /** What each core calls itself, from the `.info` files in [dir], each read once. */
    private inner class Libraries(
        private val dir: String,
    ) {
        private val names = HashMap<String, String?>()

        suspend fun nameOf(core: String): String? =
            names.getOrPut(core) {
                access.readText("$dir/${core}_libretro.info")?.let { RetroArchHistory.libraryName(core, it) }
            }
    }

    /** Each game's core, by the [history] first. A playlist that can't be read is passed over. */
    private suspend fun cores(
        config: RetroArchConfig,
        history: Map<String, PlayedWith>,
    ): Map<String, PlayedWith> {
        val playlists =
            access
                .walk(config.playlistDir, 1)
                ?.entries
                .orEmpty()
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

    /**
     * RetroArch's own files for a core, in `<core>/` in the config folder. The override files are
     * `<core>.cfg`, `<content folder>.cfg` and `<game>.cfg`, loaded in that order (configuration.c,
     * config_load_override). The core options are in `.opt` files. Each core's folder is listed
     * once, and only the files in it are read.
     */
    private inner class CoreFiles(
        private val config: RetroArchConfig,
    ) {
        private val dir = config.overridesDir
        private val listed = HashMap<String, Set<String>>()
        private val read = HashMap<String, String?>()

        private suspend fun namesIn(library: String): Set<String> =
            listed.getOrPut(library) {
                access
                    .walk("$dir/$library", 1)
                    ?.entries
                    .orEmpty()
                    .filter { !it.isDirectory }
                    .map { it.path }
                    .toSet()
            }

        private suspend fun text(path: String): String? = read.getOrPut(path) { access.readText(path) }

        private fun folderOf(content: String) = content.substringBeforeLast('/').substringAfterLast('/')

        private fun gameOf(content: String) = content.substringAfterLast('/').substringBeforeLast('.')

        suspend fun overrides(
            library: String,
            content: String,
        ): List<String> {
            if (!config.overrides) return emptyList()
            val names = namesIn(library)
            return listOf(library, folderOf(content), gameOf(content))
                .map { "$it.cfg" }
                .filter { it in names }
                .mapNotNull { text("$dir/$library/$it") }
        }

        /**
         * The options that move saves, from the one file RetroArch takes them from (runloop.c,
         * runloop_init_core_options_path): the game's, its folder's, the core's or the shared one.
         */
        suspend fun options(
            library: String,
            content: String,
            files: CoreOptionFiles,
        ): Map<String, String> {
            val names = namesIn(library)
            val own =
                (if (files.perGame) listOf(gameOf(content), folderOf(content)) else emptyList()) +
                    (if (files.perCore) listOf(library) else emptyList())
            val file = own.map { "$it.opt" }.firstOrNull { it in names }?.let { "$dir/$library/$it" } ?: files.shared
            return text(file)?.let(CoreSaves::optionsIn).orEmpty()
        }
    }

    private data class Placement(
        val core: String,
        val saves: String,
        val states: String,
        val options: Map<String, String>,
    ) {
        /** Both folders sit below the group's root, so neither is the root itself. */
        fun group(
            definition: EmulatorDefinition,
            paths: Set<String>,
            contents: Map<String, String>,
            standIns: Set<String>,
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
            val standsIn = standIns.any { states == it || states.startsWith("$it/") }
            return CoreGroup(core, root, saveFolder, paths, options, contents, standsIn)
        }
    }

    private companion object {
        const val CONFIG = "retroarch.cfg"

        const val PLAYLIST = ".lpl"
        const val APP_DATA = "{app_data}"
        const val HOME = "RetroArch"
        const val DREAMCAST = "dc"
        const val BESIDE_THE_GAME = "the game's folder"

        /** Where Android mounts an SD card. */
        val CARD = Regex("^/storage/[0-9A-F]{4}-[0-9A-F]{4}(?=/|$)", RegexOption.IGNORE_CASE)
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

/** The file whose name RetroArch gives the saves of the game at [path]. */
private fun PlayedWith.contentOf(path: String): String =
    inside?.let { "${path.substringBeforeLast('/')}/${it.substringAfterLast('/')}" } ?: path
