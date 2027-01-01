package io.github.theprismsystem.savehalla.core.definitions

import kotlinx.serialization.Serializable

/**
 * For an app that plays only the games it has set up, each in a folder of its own: where those folders are ([at], the
 * first that has a game winning), and where in one [places] are. Games without such a folder are left alone, as the
 * app would never read a save of theirs.
 */
@Serializable
data class GameHomes(
    val at: List<GameHome>,
    val places: List<HomePlace>,
)

/**
 * The folder [path] of each game for which [marker] is there. Both are [GamePath]s, and [path] can have the parts that
 * [marker] has. `{volume}` stands for each storage volume, the internal one first.
 */
@Serializable
data class GameHome(
    val marker: String,
    val path: String = marker,
    /** The save ID of the only game that the folder is for, when its path doesn't tell. */
    val saveId: String? = null,
    /** The setting that moves [path]. A relative one is below the folder of its file. */
    val from: SaveRootSource? = null,
)

/** What sigil expects at [at], below the save root, is at [path] below a game's folder. Both are [GamePath]s. */
@Serializable
data class HomePlace(
    val at: String,
    val path: String,
)

/** Where sigil expects the saves of [game], or of none when these places don't fit its ID. */
fun GameHomes.expected(
    titleId: String,
    saveId: String,
): Set<String> {
    val parts = partsOf(titleId) + (GamePart.SAVE_ID to saveId)
    return places.mapNotNull { GamePath(it.at).of(parts) }.toSet()
}
