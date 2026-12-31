package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.settings.Settings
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

/** The layouts whose saves in RomM count as those of the game at [path] in an emulator with [layout]. */
fun Settings.layoutsOf(
    path: String,
    platform: String?,
    layout: String,
): Set<String> =
    if (platform != null && sameSaves.keeps(path)) SaveFamilies.layoutsWith(layout, platform) else setOf(layout)
