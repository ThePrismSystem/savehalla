package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.Settings.Companion.SHARED_SLOT
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import kotlinx.serialization.Serializable

/**
 * The games whose save is kept the same in every emulator: [all] of them, but for what [games] says of one, by
 * path.
 */
@Serializable
data class SameSaves(
    val all: Boolean = false,
    val games: Map<String, Boolean> = emptyMap(),
) {
    val any: Boolean get() = all || true in games.values

    fun keeps(path: String): Boolean = games[path] ?: all

    fun with(
        path: String,
        keep: Boolean,
    ): SameSaves = copy(games = if (keep == all) games - path else games + (path to keep))
}

/**
 * These settings with the games counted as not kept the same whose emulators still have different saves, as
 * [shares] and [records] tell. RomM must keep the save of each then, else one could replace the other before the
 * player chose.
 */
fun Settings.agreedBy(
    shares: ShareRecords,
    records: SyncRecords,
): Settings {
    if (!sameSaves.any) return this
    val several =
        records.games.keys
            .groupingBy { it.path }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    val apart = shares.questions.keys + (several - shares.games.keys)
    return copy(sameSaves = sameSaves.copy(games = sameSaves.games + apart.associateWith { false }))
}

/** For each RomM game of [targets], the layouts whose saves count as those of an emulator with [layout]. */
internal fun Settings.layoutsByRom(
    targets: List<GameTarget>,
    layout: String,
): (romId: Int) -> Set<String> {
    val games = targets.groupBy { it.romId }
    return { rom ->
        games[rom].orEmpty().flatMap { layoutsOf(it.game.path, it.game.platform, layout) }.toSet() + layout
    }
}

/**
 * Whether this device has another emulator whose saves the one of [key], with [layout], could use, and keeps a save in
 * each. A save of one is then no newer state of the other's.
 */
internal fun Settings.keepsApart(
    key: GameKey,
    target: GameTarget,
    layout: String,
    records: SyncRecords,
): Boolean {
    val family = SaveFamilies.layoutsWith(layout, target.game.platform.orEmpty())
    return mode == SyncMode.TWO_WAY &&
        !sameSaves.keeps(key.path) &&
        records.games.any { (other, record) ->
            other.path == key.path &&
                other.pkg != key.pkg &&
                backsUp(other.pkg) &&
                record.romId == target.romId &&
                record.slot == SHARED_SLOT &&
                record.layout != layout &&
                record.layout in family
        }
}

/** The layouts whose saves in RomM count as those of the game at [path] in an emulator with [layout]. */
fun Settings.layoutsOf(
    path: String,
    platform: String?,
    layout: String,
): Set<String> =
    if (platform != null && sameSaves.keeps(path)) SaveFamilies.layoutsWith(layout, platform) else setOf(layout)
