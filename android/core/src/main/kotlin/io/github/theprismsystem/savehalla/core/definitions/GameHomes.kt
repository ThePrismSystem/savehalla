package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.Serializable

/**
 * For an app that plays only the games it has set up, each in a folder of its own: where those folders are ([at], the
 * first that has a game winning), and where below one [places] are. Games without such a folder are left alone, as the
 * app would never read a save of theirs.
 */
@Serializable
data class GameHomes(
    val at: List<GameHome>,
    val places: List<Place>,
    /** The profile in use, for `{profile}` in the paths, while the definition's `profileFrom` names none. */
    val profile: String = "",
) {
    /** Where sigil expects the saves of a game. */
    fun expected(
        titleId: String,
        saveId: String,
    ): Set<String> {
        val parts = partsOf(titleId) + (GamePart.SAVE_ID to saveId)
        return places.mapNotNull { GamePath(it.at).of(parts) }.toSet()
    }
}

/**
 * The folder [path] of each game for which [marker] is there. Both are [GamePath]s, and [path] can have the parts that
 * [marker] has. `{volume}` stands for each storage volume, the internal one first.
 */
@Serializable
data class GameHome(
    val marker: String,
    val path: String = marker,
    /** A [GamePath] below [path] that tells which games the folder is for, when [marker] doesn't. */
    val games: String? = null,
    /** The save ID of the only game that the folder is for, when nothing in it tells. */
    val saveId: String? = null,
    /** The setting that moves [path]. A relative one is below the folder of its file. */
    val from: SaveRootSource? = null,
    /** While this folder has anything in it, the app can play from there, and nothing tells which one it uses. */
    val unless: String? = null,
    /**
     * Where older versions of the app kept the game's saves, a [GamePath] with the parts that [marker] has. While it
     * has files and [path] isn't there, the app hasn't moved them yet.
     */
    val older: String? = null,
)
