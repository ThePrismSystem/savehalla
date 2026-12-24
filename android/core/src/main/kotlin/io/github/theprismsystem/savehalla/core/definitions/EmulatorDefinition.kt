package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What SaveHalla knows about one emulator: its packages, its sigil layout (also its emulator tag in
 * RomM), what it opens, where its saves are, which of its settings sigil needs, and its states.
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
    /** Candidate save roots as [PathTemplate]s; the first that exists wins. */
    val saveRoot: List<String>,
    /** A file of the emulator's that names its save root, tried before [saveRoot]. */
    val saveRootFrom: SaveRootSource? = null,
    /** The emulator's settings that move games' save folders out of the save root. */
    val saveFolders: SaveFolders? = null,
    val options: List<OptionSource> = emptyList(),
    val states: List<StateRule> = emptyList(),
    /** Memory cards are named after the game's title, so a game's card is found by the IDs on it. */
    val cardsNamedByTitle: Boolean = false,
    /** The emulator's settings that name its game folders. */
    val gameFolders: List<GameFolderSource> = emptyList(),
    /** Paths relative to a folder that make it one game, such as a Vita app's `sce_sys/param.sfo`. */
    val folderGames: List<String> = emptyList(),
    /** Folders below the save root whose subfolders are installed games, found by [folderGames]. */
    val installedGames: List<String> = emptyList(),
    /** The emulator's setting naming the profile it plays as; `{root}` is the save root. */
    val profileFrom: SaveRootSource? = null,
    /** Each game's layout is the core that plays it, as in RetroArch, and its saves are named after its file. */
    val perCore: Boolean = false,
    /** Saves named after each game's file, placed by melonDS Android's settings. */
    val melonSaves: MelonSaves? = null,
    /** Dolphin.ini (a [PathTemplate]), whose [Core] settings can move GameCube memory cards and GCI folders. */
    val dolphinCards: String? = null,
    /** Per-game INI files below the save root whose settings override [options]. */
    val gameSettings: GameSettingsFiles? = null,
    /** A candidate save root with nothing in it is passed over, as the emulator itself does. */
    val skipEmptyRoots: Boolean = false,
    /** Where each fact came from. */
    val sources: List<String> = emptyList(),
)

/** One of the emulator's INI settings that sigil takes as an option. [file] is relative to the save root. */
@Serializable
data class OptionSource(
    val file: String,
    val section: String,
    val key: String,
    val option: String,
    val default: String? = null,
)

/**
 * Sigil's options for this emulator. [read] gives a file's text relative to the save root, or null.
 * An option whose setting is missing takes its default, or is left out when it has none.
 */
fun EmulatorDefinition.readOptions(read: (String) -> String?): Map<String, String> {
    val files = options.map { it.file }.distinct().associateWith { file -> read(file)?.let(IniFile::parse) }
    return options
        .mapNotNull { source ->
            val value = files[source.file]?.get(source.section)?.get(source.key) ?: source.default
            value?.let { source.option to it }
        }.toMap()
}

/** melonDS Android's save settings in the preferences [file] (a [PathTemplate]); the other fields are its keys. */
@Serializable
data class MelonSaves(
    val file: String,
    /** True, or missing, puts saves beside each game. */
    val besideGameKey: String,
    /** A string set whose first value is the save folder, used when saves aren't beside the game. */
    val folderKey: String,
    /** True names saves `<game>.srm` in place of `<game>.sav`. */
    val srmKey: String,
    /** Where states go: `save_dir` (the default), `rom_dir` or `internal_dir`. */
    val stateLocationKey: String,
)

/** Whether this emulator plays [game]'s platform, aliases counted. */
fun EmulatorDefinition.plays(game: LocalGame): Boolean = PlatformSlugs.anyOf(platforms, game.platform)

/**
 * The options [game]'s own settings change, from per-game INI [files] (name to text) named as [gameSettings]
 * says. Dolphin's are `<first letter>.ini`, `<first three>.ini`, then `<six-character ID>.ini`, the later
 * winning; the game's save ID is the first four characters of that ID, so any maker code matches, and files
 * for one revision of a disc are left out, since the game's revision isn't known. DuckStation's is
 * `<serial>.ini`, and
 * PCSX2's `<serial>_<CRC>.ini`.
 */
fun EmulatorDefinition.gameOptions(
    files: Map<String, String>,
    game: GameIdentity,
): Map<String, String> {
    val parsed = ownSettings(files, game)
    return options
        .mapNotNull { source ->
            parsed.mapNotNull { it[source.section]?.get(source.key) }.lastOrNull()?.let { source.option to it }
        }.toMap()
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
            else -> {
                val id = game.saveId
                val own = Regex("${Regex.escape(id)}[A-Z0-9]{2}\\.ini")
                listOf("${id.take(1)}.ini", "${id.take(PREFIX)}.ini") + files.keys.filter { own.matches(it) }.sorted()
            }
        }
    return names.mapNotNull { files[it] }.map(IniFile::parse)
}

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
    /** The file a game's [value] for this move names, as a path below [root]: an absolute one as it is. */
    fun below(
        root: String,
        value: String,
    ): String = if (value.startsWith("/")) value else "$root/$relativeTo/$value"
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
 * The files [game]'s own settings point elsewhere, by their place below the save root: an absolute path as
 * it is, a relative one below its move's folder, which [folder] gives as a real path.
 */
fun EmulatorDefinition.gameRedirects(
    files: Map<String, String>,
    game: GameIdentity,
    folder: (String) -> String,
): Map<String, String> =
    gameMoves(files, game)
        .map { (move, value) ->
            move.file to if (value.startsWith("/")) value else "${folder(move.relativeTo)}/$value"
        }.toMap()

/** The values [game]'s own settings give its [GameSettingsFiles.moves], the later file winning. */
fun EmulatorDefinition.gameMoves(
    files: Map<String, String>,
    game: GameIdentity,
): Map<GameMove, String> {
    val moves = gameSettings?.moves.orEmpty()
    if (moves.isEmpty()) return emptyMap()
    val parsed = ownSettings(files, game)
    return moves
        .mapNotNull { move -> parsed.mapNotNull { it[move.section]?.get(move.key) }.lastOrNull()?.let { move to it } }
        .toMap()
}
