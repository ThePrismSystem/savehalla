package io.github.theprismsystem.savehalla.core.definitions

import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs

/** Whether this emulator plays [game]'s platform, aliases counted. An update or DLC is no game of its own. */
fun EmulatorDefinition.plays(game: LocalGame): Boolean =
    game.identity?.isAddOn != true &&
        (PlatformSlugs.anyOf(platforms, game.platform) || (game.platform == null && mayPlay(game)))

/** Whether [game], of a system only its file can tell, has an extension this emulator opens. */
private fun EmulatorDefinition.mayPlay(game: LocalGame): Boolean {
    val extension = game.path.substringAfterLast('.', "")
    return game.identifiedBy == null && extensions.values.any { all -> all.any { it.equals(extension, true) } }
}
