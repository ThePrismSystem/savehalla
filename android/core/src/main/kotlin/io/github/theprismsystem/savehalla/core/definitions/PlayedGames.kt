package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.TitleIds

/** Whether this emulator plays [game]'s platform, aliases counted. An update or DLC is no game of its own. */
fun EmulatorDefinition.plays(game: LocalGame): Boolean =
    !game.isAddOn &&
        // A file that another app copied to its own folder is for that app alone. An installed game, which is a
        // folder, can be installed in other emulators too.
        (game.installedBy == null || game.isFolder || game.installedBy in packages) &&
        canPlay(game) &&
        (PlatformSlugs.anyOf(platforms, game.platform) || (game.platform == null && mayPlay(game)))

/** Whether this emulator can play the game with [id] on its systems. True when the ID isn't known. */
fun EmulatorDefinition.canPlay(id: String?): Boolean =
    unplayable.none { id.orEmpty().startsWith(it, ignoreCase = true) }

/** As [canPlay], going by [game]'s ID, or the one in its file's name. */
fun EmulatorDefinition.canPlay(game: LocalGame): Boolean =
    canPlay(
        game.titleId.ifEmpty {
            TitleIds.inName(game.platform ?: platforms.first(), game.path.substringAfterLast('/')).orEmpty()
        },
    )

/** Whether the save at [path], below the save root, is of a game this emulator can't play. */
fun EmulatorDefinition.isUnplayable(path: String): Boolean =
    path.split('/').any { TITLE_FOLDER.matches(it) && !canPlay(it) }

/** The save folder of a Switch game, or what stands beside it. A user's ID is longer. */
private val TITLE_FOLDER = Regex("[0-9A-F]{16}(_.*)?", RegexOption.IGNORE_CASE)

/** Whether [game], of a system only its file can tell, has an extension this emulator opens. */
private fun EmulatorDefinition.mayPlay(game: LocalGame): Boolean {
    val extension = game.path.substringAfterLast('.', "")
    return game.identifiedBy == null && extensions.values.any { all -> all.any { it.equals(extension, true) } }
}
