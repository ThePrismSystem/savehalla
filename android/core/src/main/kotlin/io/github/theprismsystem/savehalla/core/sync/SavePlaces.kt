package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords

/** Notes where the synced saves of [targets] are, for the player. */
internal fun SyncStores.notePlaces(
    run: EmulatorRun,
    targets: List<GameTarget>,
    plan: BackupPlan,
) {
    val places =
        targets
            .associate { target ->
                GameKey(run.pkg, target.game.path) to
                    run.placesOf(target, plan.entries[target.game.path].orEmpty().keys)
            }.filterValues { it.isNotEmpty() }
    val moved = { all: SyncRecords ->
        places.filter { (key, at) -> all.games[key]?.let { it.savePlaces != at } == true }
    }
    if (moved(records.read()).isEmpty()) return
    records.update { all ->
        all.copy(
            games =
                all.games +
                    moved(all).mapValues { (key, at) ->
                        all.games.getValue(key).copy(savePlaces = at)
                    },
        )
    }
}
