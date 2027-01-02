package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.backup.PutBackNews
import java.io.File

/**
 * Which of [all] the matched games of an emulator don't sync while a save waits to go back, by path: the game itself,
 * and each other file of its RomM game, which would sync as if the first had no save.
 *
 * A copy of files on an SD card that is out holds back no other file, as that card may never return. Nor does it wait
 * any longer once the emulator has the game in another place, as the games [here] show: a run stops, or leaves the
 * game out, while the settings still name that card. That is noted for the player,
 * and the copy, kept for its full time in [ages], stays among the older saves. Without [ages], nothing ends.
 */
internal suspend fun SyncStores.heldBack(
    at: Installed,
    all: List<GameTarget>,
    access: SaveRootAccess,
    here: List<GameTarget> = emptyList(),
    ages: CopyAges? = null,
): Set<String> {
    val (away, near) = waiting(at, access) ?: return emptySet()
    if (ages != null) {
        val placed = here.map { GameKey(at.pkg, it.game.path) }.toSet()
        away.filterKeys { it in placed }.forEach { (key, path) ->
            ages.forget(File(path).name)
            records.update {
                it.withoutPutBack(key).copy(putBackNews = it.putBackNews + (key to PutBackNews(PutBackEnd.CARD_GONE)))
            }
        }
    }
    val known = records.read()
    val isOf = { keys: Set<GameKey>, target: GameTarget -> GameKey(at.pkg, target.game.path) in keys }
    val roms = near.keys.mapNotNull { known.games[it]?.romId } + all.filter { isOf(near.keys, it) }.map { it.romId }
    return all
        .filter { it.romId in roms || isOf(known.pendingPutBacks.keys, it) }
        .map { it.game.path }
        .toSet()
}

/**
 * Which of [targets] have a file in this plan that still [waits] to go back, by path, with each other game file of the
 * same RomM game. Another emulator's restore can have left that file half written.
 */
internal fun BackupPlan.halfRestored(
    targets: List<GameTarget>,
    waits: (path: String) -> Boolean,
): Set<String> {
    val roms = targets.filter { filesOf(it).any(waits) }.map { it.romId }.toSet()
    return targets.filter { it.romId in roms }.map { it.game.path }.toSet()
}

/** The copies that wait, by game: those of files on an SD card that isn't in, and the others. Null without any. */
private suspend fun SyncStores.waiting(
    at: Installed,
    access: SaveRootAccess,
): Pair<Map<GameKey, String>, Map<GameKey, String>>? {
    val pending = records.read().pendingPutBacks.filterKeys { it.pkg == at.pkg }
    if (pending.isEmpty()) return null
    val reach = at.reachAll(this, access)
    val away = pending.filterValues { KeptCopy(File(it)).let { kept -> isOnMissingCard(kept, kept.whole(), reach) } }
    return away to pending - away.keys
}

/** [access] with every folder that the emulator, one of its games or one of its parts has somewhere else. */
internal suspend fun Installed.reachAll(
    stores: SyncStores,
    access: SaveRootAccess,
): SaveRootAccess =
    redirects
        .withGames(definition, pkg, root, stores.library.read().games)
        .over(access, root)
        .overParts(definition, pkg, root)
