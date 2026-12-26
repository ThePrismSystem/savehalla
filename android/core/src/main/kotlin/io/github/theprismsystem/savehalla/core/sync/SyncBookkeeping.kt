package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.backup.withStatesByFile
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition

/**
 * These records with the profiles to choose from when [outcome] asks for one. A finished run had no
 * need to ask, so the choices go, unless the player [picked] among them and may want another.
 */
internal fun SyncRecords.withProfileQuestion(
    pkg: String,
    outcome: BackupOutcome,
    picked: String?,
): SyncRecords {
    val choices = profileChoices[pkg].orEmpty()
    return when {
        outcome is BackupOutcome.NeedsProfile -> copy(profileChoices = profileChoices + (pkg to outcome.profiles))
        outcome is BackupOutcome.Done && picked !in choices -> copy(profileChoices = profileChoices - pkg)
        else -> this
    }
}

/** Moves the states alpha.2 recorded by slot for [targets] to the files they're about. */
internal fun SyncStores.keyStatesByFile(
    pkg: String,
    definition: EmulatorDefinition,
    targets: List<GameTarget>,
) {
    val known = records.read()
    val old = targets.filter { !known.game(pkg, it.game.path)?.stateHashes.isNullOrEmpty() }
    if (old.isEmpty()) return
    records.update { all ->
        val moved =
            old.associate { target ->
                val key = GameKey(pkg, target.game.path)
                key to
                    all.games.getValue(key).withStatesByFile { path ->
                        definition
                            .stateSlot(path.substringAfterLast('/'), target, path.substringBeforeLast('/', ""))
                            ?.second
                    }
            }
        all.copy(games = all.games + moved)
    }
}

/** Drops what was recorded of a set's later discs when each synced by itself. They go with the first now. */
internal fun SyncStores.forgetLaterDiscs(
    pkg: String,
    targets: List<GameTarget>,
) {
    val later = targets.flatMap { it.otherDiscs }.map { GameKey(pkg, it.path) }.toSet()
    val known = records.read()
    if (later.none { key -> key in known.games || known.conflicts.keys.any { it.game == key } }) return
    records.update { all ->
        all.copy(games = all.games - later, conflicts = all.conflicts.filterKeys { it.game !in later })
    }
}

/** Takes back what was asked about the saves of [pkg]'s games at [paths], which don't sync for now. */
internal fun SyncStores.dropQuestions(
    pkg: String,
    paths: Set<String>,
) {
    if (paths.isEmpty()) return
    records.update { all ->
        val gone = all.conflicts.filterValues { it.pkg == pkg && it.path in paths }.keys
        all.copy(conflicts = all.conflicts - gone)
    }
}

/** The games left out with [reasons], by path, in place of what was noted for [pkg] before. */
internal fun SyncRecords.leftOutIn(
    pkg: String,
    reasons: Map<String, LeftOut>,
): Map<GameKey, LeftOut> = leftOut.filterKeys { it.pkg != pkg } + reasons.mapKeys { GameKey(pkg, it.key) }

/** Notes the matched games of [pkg]'s whose ID can't be read, so none of the saves can be told to be theirs. */
internal fun SyncStores.noteWithoutId(
    pkg: String,
    targets: List<GameTarget>,
) {
    val known = records.read()
    val now =
        known.leftOutIn(
            pkg,
            targets.filter { it.game.identity == null }.associate { it.game.path to LeftOut.NO_ID },
        )
    if (now != known.leftOut) records.update { it.copy(leftOut = now) }
}

/** Drops the errors of state files no longer in [snapshot]. One still to come from RomM is noted again. */
internal fun SyncStores.forgetGoneStates(
    pkg: String,
    targets: List<GameTarget>,
    snapshot: SaveSnapshot,
) {
    val keys = targets.map { GameKey(pkg, it.game.path) }.toSet()
    val gone = { path: String -> path !in snapshot.entries }
    if (records.read().games.none { (key, game) ->
            key in keys &&
                game.errors.states.keys
                    .any(gone)
        }
    ) {
        return
    }
    records.update { all ->
        all.copy(
            games =
                all.games.mapValues { (key, game) ->
                    if (key !in keys) return@mapValues game
                    game.copy(errors = game.errors.copy(states = game.errors.states.filterKeys { !gone(it) }))
                },
        )
    }
}
