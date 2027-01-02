package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import kotlinx.serialization.Serializable

/** How a state file names its game, compared with the game's [GameIdentity]. */
@Serializable
enum class IdForm {
    TITLE_ID,
    SAVE_ID,

    /** The serial as the disc has it, such as SLUS_201.52. */
    DISC_SERIAL,

    /** The title ID's hex read as ASCII: GameCube and Wii title ID 475A4C45 is GZLE. */
    ASCII_TITLE_ID,

    /** The game file's name without its extension, as RetroArch names states. */
    CONTENT_STEM,
}

/**
 * State files in [folder] (relative to the save root) whose names match [pattern], with groups `id` and `slot`. An
 * empty [folder] is the save root itself. A group `maker` has to be the maker of the game, where that is known.
 * [auto] ends the name of a state that the emulator makes at the end of a game and loads at the next start, after the
 * save. It follows the name of the game's file.
 */
@Serializable
data class StateRule(
    val folder: String,
    val pattern: String,
    val id: IdForm,
    val auto: String? = null,
) {
    init {
        Regex(pattern)
        require("(?<id>" in pattern && "(?<slot>" in pattern) { "A state pattern needs the groups id and slot" }
    }
}

/**
 * The slot [fileName] holds for [game], or null when it isn't one of the game's states. [stem] is the
 * game file's name without its extension, for states named after it.
 */
fun StateRule.matches(
    fileName: String,
    game: GameIdentity,
    stem: String? = null,
): Int? {
    val expected =
        when (id) {
            IdForm.TITLE_ID -> game.titleId
            IdForm.SAVE_ID -> game.saveId
            IdForm.DISC_SERIAL -> game.rawSerial
            IdForm.ASCII_TITLE_ID -> asciiOfHex(game.titleId)
            IdForm.CONTENT_STEM -> stem
        }
    val match = Regex(pattern).matchEntire(fileName)
    val named = match?.groups?.get("id")?.value
    val maker = if (MAKER in pattern) match?.groups?.get("maker")?.value else null
    val sameGame =
        expected != null &&
            named != null &&
            named.equals(expected, ignoreCase = true) &&
            (maker == null || game.maker == null || maker == game.maker)
    // RetroArch's first slot has no number: Game.state.
    return if (sameGame) {
        match.groups["slot"]
            ?.value
            ?.ifEmpty { "0" }
            ?.toIntOrNull()
    } else {
        null
    }
}

/** Where a state named [fileName] sits, relative to the save root. */
fun StateRule.pathOf(fileName: String): String = if (folder.isEmpty()) fileName else "$folder/$fileName"

private const val MAKER = "(?<maker>"
private const val HEX = 16
private const val WII_TITLE = 16

internal fun asciiOfHex(hex: String): String? {
    // A Wii title's ID is two halves. The second is the game's.
    val own = if (hex.length == WII_TITLE) hex.takeLast(WII_TITLE / 2) else hex
    val bytes =
        own
            .takeIf { it.isNotEmpty() && it.length % 2 == 0 }
            ?.chunked(2)
            ?.map { it.toIntOrNull(HEX) }
            .orEmpty()
    if (bytes.isEmpty() || null in bytes) return null
    return bytes.filterNotNull().joinToString("") { it.toChar().toString() }
}

/**
 * Whether [path], relative to the save root, is a state rather than a save. That is any file in
 * [folder]. Where saves share the folder ([saveFolder], as RetroArch allows), only files named like
 * states count. So do those in the save root itself, which has the emulator's other files too.
 */
fun StateRule.holds(
    path: String,
    saveFolder: String?,
): Boolean {
    val isHere = if (folder.isEmpty()) '/' !in path else path.startsWith("$folder/")
    val isShared = folder.isEmpty() || folder == saveFolder
    return isHere && (!isShared || Regex(pattern).matches(path.substringAfterLast('/')))
}
