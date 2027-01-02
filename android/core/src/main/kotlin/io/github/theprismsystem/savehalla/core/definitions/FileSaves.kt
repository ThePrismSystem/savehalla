package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.Serializable

/** Where an emulator puts saves that it names after the game's file. */
@Serializable
enum class SavePlace {
    BESIDE_GAME,

    /** The folder the player chose. */
    CHOSEN,

    /** The app's own folder. */
    APP,
}

/** What an emulator names a game's saves after. */
@Serializable
enum class SaveName {
    GAME_FILE,

    /** An N64 game's own name and its SHA-256, as Gopher64 does. */
    N64_HASH,
}

/**
 * Saves named after each game's file. Paths are [PathTemplate]s, in which `{profile}` is the folder of the player's
 * [profile] with a slash before it, and `{settings}` the end of the name of that profile's settings. Both are empty
 * for the first profile.
 */
@Serializable
data class FileSaves(
    /** The preferences with the keys below. An emulator without settings for its saves has none of them. */
    val file: String? = null,
    val placeKey: String? = null,
    /** What the values of [placeKey] mean. Any other one, or none, is [place]. */
    val places: Map<String, SavePlace> = emptyMap(),
    val place: SavePlace = SavePlace.BESIDE_GAME,
    /** The chosen folder, or a string set whose first value it is. */
    val folderKey: String? = null,
    /** The folder in the chosen one that has the saves. Without it, the chosen folder itself does. */
    val chosenSubfolder: String? = null,
    /** Where saves go when the player's choice is a folder and none is chosen. */
    val unchosen: SavePlace = SavePlace.BESIDE_GAME,
    /** The app's own folder, which also has the saves of a game whose own folder the app doesn't know. */
    val appFolder: String,
    /** The folder of states beside [appFolder], when they aren't with the saves there. */
    val appStates: String? = null,
    /** A save still in [appFolder] goes to the place of the settings when its game starts, unless there is one. */
    val movesOut: Boolean = false,
    val otherLayout: OtherLayout? = null,
    /** Where states go: `save_dir` (the default), `rom_dir` or `internal_dir`. Without it, they are with the saves. */
    val stateLocationKey: String? = null,
    /** A string set of the folders the library covers. Without this, the app knows the folder of each game. */
    val searchDirsKey: String? = null,
    val profile: SaveProfile? = null,
    /** The core of each platform, for an app that has one for each. */
    val cores: Map<String, PlatformCore> = emptyMap(),
    /** The app plays from copies in [appFolder] and puts them in the chosen folder. */
    val workingCopies: WorkingCopies? = null,
    /** The app looks for each game's save in several folders. */
    val search: SaveSearch? = null,
    val name: SaveName = SaveName.GAME_FILE,
    /** A game in an archive has saves named after the archive. If not, SaveHalla leaves those games alone. */
    val archives: Boolean = true,
) {
    init {
        val keys = listOfNotNull(placeKey, folderKey, stateLocationKey, searchDirsKey, search?.chosenKey)
        require(file != null || keys.isEmpty()) { "The keys ${keys.joinToString()} need the file they are in" }
        require(placeKey != null || places.isEmpty()) { "Only the value of a key can tell the place of the saves" }
        requireBelowRoot(chosenSubfolder.orEmpty(), appStates.orEmpty())
    }
}

/**
 * The preferences with the folders where an app looks for a game's save. The first folder that has one is the one in
 * use, and a new save goes to the chosen folder. Without one, it goes to the first.
 */
@Serializable
data class SaveSearch(
    /** Before the name of a game's file: the only folder for that game. */
    val ownKey: String,
    /** The folder in place of the app's own. */
    val chosenKey: String,
    /** More folders, one in each line. */
    val moreKey: String,
    /** The platforms whose games are looked for in the folder of the game first. */
    val besideFirst: List<String> = emptyList(),
)

/**
 * How an app that plays from copies of the saves in the chosen folder tells which are in step. The preference in
 * [stamps] with the name of the save, without its ending, is the time its copy had when it last was. [formatKey],
 * before the link of the chosen folder, is the preference with the folder's save format, of which SaveHalla reads
 * [format] only. A folder without one has that format. While there is a preference [changingKey] with that link, the
 * app still changes the format.
 */
@Serializable
data class WorkingCopies(
    val stamps: String,
    val formatKey: String,
    val format: String,
    val changingKey: String? = null,
)

/** The [layout] of a core's saves, and the folder of its states beside that of the saves, if they sync. */
@Serializable
data class PlatformCore(
    val layout: String,
    val states: String? = null,
    /** Layouts of files the core also opens: of them all, the newest one is the save. */
    val orNewer: List<String> = emptyList(),
    /** The layout of a file the core opens only when there is none of the above. */
    val orElse: String? = null,
    val other: OtherCore? = null,
)

/**
 * Another core the player can pick, which opens saves of [layout] only. It's picked when [key] holds [value] in the
 * [HarmonyPrefs] in [folder]. Without a pick, it's in use while the app's folder has any of its saves.
 */
@Serializable
data class OtherCore(
    val folder: String,
    val key: String,
    val value: String,
    val layout: String,
)

/** The [layout] of the saves while the preference [key] is on. */
@Serializable
data class OtherLayout(
    val key: String,
    val layout: String,
    val perGame: PerGamePrefs? = null,
)

/**
 * A game's own preferences in [folder], which count while [onKey] is on. [name] is the file's, where `{game}` is the
 * hash of the game file's name without its ending.
 */
@Serializable
data class PerGamePrefs(
    val folder: String,
    val name: String,
    val onKey: String,
)

/**
 * The player's profile, which the preference [key] in [file] names. One other than [first] has a folder and settings
 * of its own, named [folder] and [settings] with the hash of its name.
 */
@Serializable
data class SaveProfile(
    val file: String,
    val key: String,
    val first: String,
    val folder: String,
    val settings: String,
)
