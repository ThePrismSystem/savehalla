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

/**
 * Saves named after each game's file. Paths are [PathTemplate]s, in which `{profile}` is the folder of the player's
 * [profile] with a slash before it, and `{settings}` the end of the name of that profile's settings. Both are empty
 * for the first profile.
 */
@Serializable
data class FileSaves(
    /** The preferences with the keys below. */
    val file: String,
    val placeKey: String,
    /** What the values of [placeKey] mean. Any other one, or none, is beside the game. */
    val places: Map<String, SavePlace>,
    /** The chosen folder, or a string set whose first value it is. */
    val folderKey: String,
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
