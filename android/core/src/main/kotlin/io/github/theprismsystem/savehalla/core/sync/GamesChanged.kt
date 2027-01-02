package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.forRom

/** RomM has another game under an ID that this run matched. */
internal class GamesChanged : Exception()

/**
 * Throws [GamesChanged] when a save would go to, or come from, another game than the player's. RomM can give a game's
 * ID to another one after it went back to a backup. Then it no longer has the save last synced either, so only for
 * such saves [sameGames] asks RomM. Nothing goes up of a save that can't be read, so it asks nothing for that.
 */
internal suspend fun requireSameGames(
    steps: List<TwoWayStep>,
    records: Map<String, GameRecord>,
    remote: RemoteView,
    sameGames: suspend (Set<Int>) -> Boolean,
) {
    val doubtful =
        steps
            .filter { it.save == SyncAction.DOWNLOAD || (it.save == SyncAction.UPLOAD && !it.isUnread) }
            .map { it.decision.target }
            .filter { remote.lacksSaveOf(records[it.game.path].forRom(it.romId)) }
            .map { it.romId }
            .toSet()
    if (doubtful.isNotEmpty() && !sameGames(doubtful)) throw GamesChanged()
}

/**
 * Runs [block], which is told how to check RomM's games. When one of them [GamesChanged], it reads them all with
 * [readAgain] and runs [block] once more with what it read.
 */
internal suspend fun <T> EmulatorSync.withSameGames(
    readAgain: suspend () -> Unit,
    block: suspend (sameGames: suspend (Set<Int>) -> Boolean) -> T,
): T =
    try {
        block(catalog::stillHas)
    } catch (_: GamesChanged) {
        readAgain()
        block { true }
    }
