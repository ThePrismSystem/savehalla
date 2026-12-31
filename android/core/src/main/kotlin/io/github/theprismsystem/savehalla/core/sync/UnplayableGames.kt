package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.canPlay

/**
 * Forgets what is noted for [pkg] of games it can't play. An older version took Switch 2 games for those of a
 * Switch emulator, and no sync would settle their questions any more.
 */
internal fun SyncStores.forgetUnplayable(
    definition: EmulatorDefinition,
    pkg: String,
) {
    if (definition.unplayable.isEmpty()) return
    val paths =
        library
            .read()
            .games
            .filterNot(definition::canPlay)
            .map { it.path }
            .toSet()
    val all = records.read()
    if ((all.games.keys + all.leftOut.keys + all.conflicts.keys.map { it.game }).none {
            it.pkg == pkg &&
                it.path in paths
        }
    ) {
        return
    }
    records.update { now ->
        now.copy(
            games = now.games.filterKeys { it.pkg != pkg || it.path !in paths },
            leftOut = now.leftOut.filterKeys { it.pkg != pkg || it.path !in paths },
            conflicts = now.conflicts.filterKeys { it.game.pkg != pkg || it.game.path !in paths },
            answers = now.answers.filterKeys { it.game.pkg != pkg || it.game.path !in paths },
        )
    }
}
