package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What SaveHalla knows about one emulator:
 * - its packages
 * - its sigil layout, which is also its emulator tag in RomM
 * - what it opens
 * - where its saves are
 * - which of its settings sigil needs
 * - its states
 */
@Serializable
data class EmulatorDefinition(
    val id: String,
    val name: String,
    val packages: List<String>,
    val layout: String,
    val platforms: List<String>,
    /** Sigil platform slug to lower-case file extensions, without the dot. */
    val extensions: Map<String, List<String>>,
    /** Candidate save roots as [PathTemplate]s. The first that exists wins. */
    val saveRoot: List<String>,
    /** The emulator's settings that name its save root, the first that does winning, tried before [saveRoot]. */
    val saveRootFrom: List<SaveRootSource> = emptyList(),
    /** A folder that tells which of [saveRoot] is in use when several exist: the first that holds it. */
    val saveRootHolds: String? = null,
    /** The emulator's settings that move games' save folders out of the save root. */
    val saveFolders: SaveFolders? = null,
    val options: List<OptionSource> = emptyList(),
    /**
     * The [options] that name the card in each slot, where a slot can be empty. Sigil would then take a card with
     * its default name, which the emulator doesn't use.
     */
    val cardSlots: List<String> = emptyList(),
    val states: List<StateRule> = emptyList(),
    /**
     * The name that RomM keeps with the states of each package. A package gets only the states with its own, so
     * those that can load each other's have the same one. One without a name here has its states to itself.
     */
    val stateMakers: Map<String, String> = emptyMap(),
    /**
     * Whether a state in RomM without a maker can be this emulator's. Earlier versions sent them so, but another
     * emulator with the same layout has to have made one if SaveHalla didn't support this one then.
     */
    val unnamedStates: Boolean = true,
    /** Memory cards are named after the game's title, so a game's card is found by the IDs on it. */
    val cardsNamedByTitle: Boolean = false,
    /** The emulator's settings that name its game folders. */
    val gameFolders: List<Setting> = emptyList(),
    /** Paths relative to a folder that make it one game, such as a Vita app's `sce_sys/param.sfo`. */
    val folderGames: List<String> = emptyList(),
    /** Folders below the save root whose subfolders are installed games, found by [folderGames]. */
    val installedGames: List<String> = emptyList(),
    /** Folders below the save root with games that the app copied there. Only for [fileSaves], as none is opened. */
    val ownGames: List<String> = emptyList(),
    /** While this file is there, a [PathTemplate], the app has saves that it still has to put in place itself. */
    val unfinished: String? = null,
    /** ScummVM's `scummvm.ini`, a [PathTemplate], which has its games with the folder of each. */
    val gameList: String? = null,
    /** The emulator's setting naming the profile it plays as. `{root}` is the save root. */
    val profileFrom: Setting? = null,
    /** Each game's layout is the core that plays it, as in RetroArch, and its saves are named after its file. */
    val perCore: Boolean = false,
    /** Saves named after each game's file, placed by the emulator's settings. */
    val fileSaves: FileSaves? = null,
    /** The files of each game, for a [layout] of SaveHalla's own. */
    val packed: PackedSaves? = null,
    /** Saves that the app has in places and layouts of their own. */
    val parts: List<SavePart> = emptyList(),
    /** Dolphin.ini (a [PathTemplate]), whose [Core] settings can move GameCube memory cards and GCI folders. */
    val dolphinCards: String? = null,
    /** Per-game INI files below the save root whose settings override [options]. */
    val gameSettings: GameSettingsFiles? = null,
    /** Memory cards of each game's own that a preference turns on, as ARMSX2 has. */
    val ownCards: OwnCards? = null,
    /** Each game's own settings kept as a preference, which override [options]. */
    val gamePreferences: GamePreferences? = null,
    /** Saves the emulator can have that SaveHalla doesn't back up, and what to tell the player of them. */
    val unread: List<UnreadSaves> = emptyList(),
    /** Platforms whose games it opens from a zip or 7z as well. */
    val zipped: List<String> = emptyList(),
    /** A candidate save root with nothing in it is passed over, as the emulator itself does. */
    val skipEmptyRoots: Boolean = false,
    /** What each package is called, where [name] is that of a family of apps or of another one in it. */
    val names: Map<String, String> = emptyMap(),
    /** The label Android shows for a package whose name is that of another app, by which the two are told apart. */
    val labels: Map<String, String> = emptyMap(),
    /** The key file the player gave the emulator, a [PathTemplate], which its encrypted games are read with. */
    val keyFile: String? = null,
    /**
     * How the IDs start of the games on [platforms] it can't play, as RomM and sigil count Switch 2 games as
     * Switch games.
     */
    val unplayable: List<String> = emptyList(),
    /** Where each fact came from. */
    val sources: List<String> = emptyList(),
) {
    init {
        require(!(perCore && fileSaves != null)) { "$id can't both save per core and name saves after the game's file" }
        require(packages.containsAll(labels.keys)) { "$id has a label for a package it doesn't have" }
        require(packages.containsAll(names.keys)) { "$id has a name for a package it doesn't have" }
        require(packages.containsAll(stateMakers.keys)) { "$id has a state maker for a package it doesn't have" }
        require(options.map { it.option }.containsAll(cardSlots)) { "$id has a card slot that is no option" }
        (installedGames + ownGames).forEach { requireBelowRoot(it) }
    }

    /**
     * [options] with the cards in use first in [cardSlots], and the name of no card after them. Sigil makes the card
     * of the first slot when it isn't there, and refuses one card in two slots.
     */
    fun withCards(options: Map<String, String>): Map<String, String> {
        val used = cardSlots.mapNotNull { options[it]?.ifEmpty { null } }.distinctBy { it.lowercase() }
        return options + cardSlots.zip(used + List(cardSlots.size) { NO_CARD })
    }

    /** Whether no card is in use, by the [options] from [withCards]. A save would go to one the emulator ignores. */
    fun hasNoCard(options: Map<String, String>): Boolean =
        cardSlots.isNotEmpty() && cardSlots.all { options[it] == NO_CARD }

    /** The name of [pkg] in [stateMakers]. */
    fun stateMaker(pkg: String): String = stateMakers[pkg] ?: pkg

    /** The makers in RomM of the states that [pkg] can use, with null for a state that has none. */
    fun usableMakers(pkg: String): Set<String?> =
        if (unnamedStates) setOf(stateMaker(pkg), null) else setOf(stateMaker(pkg))

    /** How the emulator lays out its saves. */
    val saveModel: SaveModel
        get() =
            when {
                fileSaves != null -> SaveModel.FileNamed(fileSaves)
                perCore -> SaveModel.PerCore
                parts.isNotEmpty() -> SaveModel.InParts
                else -> SaveModel.Plain
            }
}

/** Refuses a path that leaves the save root, where a definition needs one below it. */
internal fun requireBelowRoot(vararg paths: String) =
    paths.forEach { path ->
        require(!path.startsWith("/") && ".." !in path.split('/')) { "$path has to be below the save root" }
    }

/**
 * The name of no card, for an emulator with none in use. Version 0.1.0-beta.1 could make a card with the name
 * "no card in use.ps2", which a player can have picked since.
 */
private const val NO_CARD = "savehalla no card.ps2"

/** How an emulator lays out its saves, which decides how a sync finds them. */
sealed interface SaveModel {
    /** In its save root, as the definition's layout says. */
    data object Plain : SaveModel

    /** Each game's layout is the core that plays it, and its saves are named after its file, as in RetroArch. */
    data object PerCore : Grouped

    /** As [Plain], beside the [EmulatorDefinition.parts]. */
    data object InParts : Grouped

    /** Named after each game's file and placed by the emulator's settings, as melonDS Android does. */
    data class FileNamed(
        val saves: FileSaves,
    ) : Grouped

    /** Games in several save folders, synced a group at a time. */
    sealed interface Grouped : SaveModel
}

/** One of the emulator's settings that sigil takes as an [option]. */
@Serializable
data class OptionSource(
    val setting: Setting,
    val option: String,
    val default: String? = null,
)

/**
 * Per-game memory cards that the boolean preference [key] in [file] (a [PathTemplate]) turns on. A
 * game whose [option] is still [defaultCard] then plays [card], `{serial}` standing for its serial.
 * ARMSX2's are so.
 */
@Serializable
data class OwnCards(
    val file: String,
    val key: String,
    val option: String,
    val defaultCard: String,
    val card: String,
)

/**
 * Each game's own settings as a JSON object in [file] (a [PathTemplate]): either the preference `<keyPrefix><serial>`,
 * or one in a [list]. [fields] are sigil's options and the field that changes each.
 */
@Serializable
data class GamePreferences(
    val file: String,
    val fields: Map<String, String>,
    val keyPrefix: String? = null,
    val list: SettingsList? = null,
) {
    init {
        require((keyPrefix == null) != (list == null)) { "The settings of a game are found in one way" }
    }

    /** Each game's settings in the file's [text], by its serial. */
    fun read(text: String): Map<String, String> = list?.read(text) ?: preferencesFrom(text, keyPrefix.orEmpty())
}

/** The list [name] of a JSON file, with an object for each game that has its serial in the field [serial]. */
@Serializable
data class SettingsList(
    val name: String,
    val serial: String,
) {
    fun read(text: String): Map<String, String> =
        jsonObjects(text, name).mapNotNull { game -> jsonField(game, serial)?.let { it to game } }.toMap()
}

/**
 * Files whose path below the save root matches [pattern] aren't backed up. [note] tells the player, `{name}` standing
 * for the emulator.
 */
@Serializable
data class UnreadSaves(
    val pattern: String,
    val note: String,
)

/** What to tell the player about saves among [files], paths below the save root, that aren't backed up. */
fun EmulatorDefinition.unreadNotes(files: List<String>): List<String> =
    unread
        .filter { saves ->
            Regex(saves.pattern).let { pattern ->
                files.any(pattern::matches)
            }
        }.map { it.note.replace("{name}", name) }

/**
 * Sigil's options for this emulator. [read] gives a file's text by its [PathTemplate], or null.
 * An option whose setting is missing takes its default, or is left out when it has none.
 */
fun EmulatorDefinition.readOptions(read: (String) -> String?): Map<String, String> {
    val texts = options.map { it.setting.file }.distinct().associateWith(read)
    return options
        .mapNotNull { source ->
            val value = texts[source.setting.file]?.let(source.setting::value) ?: source.default
            value?.let { source.option to it }
        }.toMap()
}

/**
 * The options [game]'s own settings change, from per-game INI [files] (name to text) named as
 * [gameSettings] says.
 *
 * Dolphin's are `<first letter>.ini`, `<first three>.ini`, then `<six-character ID>.ini`, the later
 * winning. The game's save ID is the first four characters of that ID, so any maker code matches.
 * Files for one revision of a disc are left out, since the game's revision isn't known.
 *
 * DuckStation's is `<serial>.ini`, and PCSX2's `<serial>_<CRC>.ini`.
 */
fun EmulatorDefinition.gameOptions(
    files: Map<String, String>,
    game: GameIdentity,
): Map<String, String> {
    val parsed = ownSettings(files, game)
    return options
        .filter { it.setting.format != SettingFormat.PREFS_OBJECT }
        .mapNotNull { (setting, option) ->
            parsed.mapNotNull { it[setting.section]?.get(setting.key) }.lastOrNull()?.let { option to it }
        }.toMap()
}

/** The options [game]'s own [preferences] change, from its serial to its JSON object. */
fun EmulatorDefinition.preferredOptions(
    preferences: Map<String, String>,
    game: GameIdentity,
): Map<String, String> {
    val own = preferences[game.titleId]
    val fields = gamePreferences?.fields
    if (own == null || fields == null) return emptyMap()
    return fields.mapNotNull { (option, field) -> jsonField(own, field)?.let { option to it } }.toMap()
}

/** [game]'s own settings files among [files], parsed, in the order the emulator layers them. */
private fun EmulatorDefinition.ownSettings(
    files: Map<String, String>,
    game: GameIdentity,
): List<Map<String, Map<String, String>>> {
    val names =
        when (gameSettings?.naming) {
            GameSettingsNaming.SERIAL -> listOf("${game.titleId}.ini")
            GameSettingsNaming.SERIAL_CRC -> {
                val own = Regex("${Regex.escape(game.titleId)}_[0-9A-Fa-f]{8}\\.ini")
                files.keys.filter { own.matches(it) }.sorted()
            }
            // Without per-game settings there are no files to name.
            null -> emptyList()
            // The longer the name, the fewer games the file is for.
            GameSettingsNaming.DOLPHIN ->
                files.keys
                    .filter { isDolphinSettingsOf(it, game.saveId) }
                    .sortedWith(compareBy({ it.length }, { it }))
        }
    return names.mapNotNull { files[it] }.map(IniFile::parse)
}

/** Whether [name] is a settings file Dolphin reads for the game with the four-character [id]. */
fun isDolphinSettingsOf(
    name: String,
    id: String,
): Boolean =
    id.length >= PREFIX &&
        (
            name == "${id.take(1)}.ini" ||
                name == "${id.take(PREFIX)}.ini" ||
                Regex("${Regex.escape(id)}[A-Z0-9]{2}\\.ini").matches(name)
        )

/** Dolphin's per-game settings for every region of a game are named after the ID's first three characters. */
private const val PREFIX = 3

/**
 * A [folder] below the save root of per-game INI files, named after each game as [naming] says. [moves] are
 * files a game's own settings can point elsewhere.
 */
@Serializable
data class GameSettingsFiles(
    val folder: String,
    val naming: GameSettingsNaming,
    val moves: List<GameMove> = emptyList(),
    /** The settings the emulator ships for games, a [PathTemplate], which [folder]'s win over. */
    val shipped: String? = null,
    /** NetherSX2's list of games, a [PathTemplate]: with it, files named `<CRC>.ini` count for the game it lists. */
    val gameList: String? = null,
    /**
     * One file for all games, a [PathTemplate], in place of [folder]: a game's settings are in the section named after
     * its serial, each as `<section>.<key>`. Flycast's are so.
     */
    val sectionsIn: String? = null,
)

/**
 * A [file] below the save root that a game's own [key] in [section] points elsewhere, below the [relativeTo]
 * folder when relative: DuckStation's own shared card for a game.
 */
@Serializable
data class GameMove(
    val file: String,
    val section: String,
    val key: String,
    val relativeTo: String,
) {
    init {
        requireBelowRoot(file, relativeTo)
    }

    /** The file a game's [value] for this move names, as a path below [root]: an absolute one as it is. */
    fun below(
        root: String,
        value: String,
    ): String = fileAt(value) { "$root/$it" }

    /** As [below], where [folder] gives the real path of a folder below the save root. */
    fun fileAt(
        value: String,
        folder: (String) -> String,
    ): String = if (value.startsWith("/")) value else "${folder(relativeTo)}/$value"
}

@Serializable
enum class GameSettingsNaming {
    /** Dolphin's: `<first letter>.ini`, `<first three>.ini` and `<six-character ID>.ini`, the later winning. */
    @SerialName("dolphin")
    DOLPHIN,

    /** DuckStation's: `<serial>.ini`. */
    @SerialName("serial")
    SERIAL,

    /** PCSX2's: `<serial>_<CRC>.ini`, the CRC being eight hex digits. */
    @SerialName("serial-crc")
    SERIAL_CRC,
}

/**
 * The files [game]'s own settings point elsewhere, by their place below the save root. An absolute
 * path is used as it is. A relative one is below its move's folder, which [folder] gives as a real
 * path.
 */
fun EmulatorDefinition.gameRedirects(
    files: Map<String, String>,
    game: GameIdentity,
    folder: (String) -> String,
): Map<String, String> =
    gameMoves(files, game)
        .map { (move, value) -> move.file to move.fileAt(value, folder) }
        .toMap()

/**
 * The values [game]'s own settings give its [GameSettingsFiles.moves] and its own Dolphin card, the later file
 * winning.
 */
fun EmulatorDefinition.gameMoves(
    files: Map<String, String>,
    game: GameIdentity,
): Map<GameMove, String> {
    val moves = gameSettings?.moves.orEmpty()
    if (moves.isEmpty() && dolphinCards == null) return emptyMap()
    val parsed = ownSettings(files, game)
    val cards = if (dolphinCards == null) emptyMap() else DolphinCards.ofGame(parsed)
    return moves
        .mapNotNull { move -> parsed.mapNotNull { it[move.section]?.get(move.key) }.lastOrNull()?.let { move to it } }
        .toMap() + cards.mapKeys { (file, _) -> GameMove(file, "Core", "MemcardAPath", "GC") }
}
