package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.match.TitleIds

/** Whether this emulator plays [game]'s platform, aliases counted. An update or DLC is no game of its own. */
fun EmulatorDefinition.plays(game: LocalGame): Boolean =
    !game.isAddOn &&
        canPlay(idOf(game)) &&
        (PlatformSlugs.anyOf(platforms, game.platform) || (game.platform == null && mayPlay(game)))

/** Whether this emulator can play the game with [id] on its systems. True when the ID isn't known. */
fun EmulatorDefinition.canPlay(id: String?): Boolean =
    unplayable.none { id.orEmpty().startsWith(it, ignoreCase = true) }

/** Whether the save at [path], below the save root, is of a game this emulator can't play. */
fun EmulatorDefinition.isUnplayable(path: String): Boolean =
    path.split('/').any { folder -> folder.length >= SWITCH_ID && !canPlay(folder) }

private fun EmulatorDefinition.idOf(game: LocalGame): String? =
    game.titleId.ifEmpty {
        TitleIds.inName(game.platform ?: platforms.first(), game.path.substringAfterLast('/')).orEmpty()
    }

/** The length of a Switch ID. */
private const val SWITCH_ID = 16

/** Whether [game], of a system only its file can tell, has an extension this emulator opens. */
private fun EmulatorDefinition.mayPlay(game: LocalGame): Boolean {
    val extension = game.path.substringAfterLast('.', "")
    return game.identifiedBy == null && extensions.values.any { all -> all.any { it.equals(extension, true) } }
}
