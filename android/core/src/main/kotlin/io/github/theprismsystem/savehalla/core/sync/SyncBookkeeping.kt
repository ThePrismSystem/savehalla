package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameErrors
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.SwitchFolders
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

/**
 * Moves what was recorded of [pkg]'s Switch updates and DLC to their games among [targets], from when each was
 * taken for a game. A game with a newer record of its own keeps that. One whose game isn't among them waits.
 */
internal fun SyncStores.giveAddOnsToTheirGames(
    pkg: String,
    targets: List<GameTarget>,
) {
    val addOns =
        library
            .read()
            .games
            .filter { it.isAddOn }
            .associate { GameKey(pkg, it.path) to it.titleId }
    val games = targets.groupBy { it.game.titleId }

    // Of two files of one game, that of the same RomM game takes the record.
    fun moves(all: SyncRecords) =
        all.games.filterKeys { it in addOns }.mapNotNull { (key, record) ->
            games[addOns[key]]?.maxBy { it.romId == record.romId }?.let { Move(key, record, it) }
        }
    val known = records.read()
    if (known.conflicts.keys.none { it.game in addOns } && moves(known).isEmpty()) return
    records.update { all ->
        val moves = moves(all)
        // The last one stands: that of the game's own RomM game, then the newest.
        val own =
            moves.map { it.to }.distinct().mapNotNull { to ->
                GameKey(pkg, to.game.path).let { key -> all.games[key]?.let { Move(key, it, to) } }
            }
        val moved =
            (moves + own)
                .sortedWith(compareBy({ it.record.romId == it.to.romId }, { it.record.inRommAtMs }))
                .associate { GameKey(pkg, it.to.game.path) to it.record }
        all.copy(
            games = all.games - moves.map { it.from }.toSet() + moved,
            conflicts = all.conflicts.filterKeys { it.game !in addOns },
        )
    }
}

private class Move(
    val from: GameKey,
    val record: GameRecord,
    val to: GameTarget,
)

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

/** Drops the questions and errors of [pkg]'s games at [paths], which are left alone and so tried no more. */
internal fun SyncStores.leaveAlone(
    pkg: String,
    paths: Set<String>,
) {
    dropQuestions(pkg, paths)
    val failed = { key: GameKey, record: GameRecord ->
        key.pkg == pkg && key.path in paths && record.errors != GameErrors()
    }
    if (records.read().games.none { failed(it.key, it.value) }) return
    records.update { all ->
        all.copy(
            games =
                all.games.mapValues { (key, it) ->
                    if (failed(key, it)) it.copy(errors = GameErrors()) else it
                },
        )
    }
}

/** What a game's own save folder can't also hold: the save folders of the emulators, and the game files. */
internal fun SyncStores.foldersInUse(): Set<String> =
    records.read().let { all ->
        // An emulator's settings can keep its saves far from its root. Those that keep them by title ID share a
        // game's folder on purpose, and their own check is in SwitchFolders.
        val real = all.games.values.filter { it.layout != null && it.layout != SwitchFolders.LAYOUT }
        all.saveRoots.values.toSet() + real.flatMap { it.saveFolders }
    } + settings.read().gameFolders + library.read().games.map { it.path }

/** The games left out with [reasons], by path, in place of what was noted for [pkg] before. */
internal fun SyncRecords.leftOutIn(
    pkg: String,
    reasons: Map<String, LeftOut>,
): Map<GameKey, LeftOut> = leftOut.filterKeys { it.pkg != pkg } + reasons.mapKeys { GameKey(pkg, it.key) }

/** Notes the matched games of [pkg]'s that can't be backed up: without an ID, or with a [shared] save folder. */
internal fun SyncStores.noteLeftOut(
    pkg: String,
    targets: List<GameTarget>,
    shared: Set<String>,
) {
    val known = records.read()
    val now =
        known.leftOutIn(
            pkg,
            targets.filter { it.game.identity == null }.associate { it.game.path to LeftOut.NO_ID } +
                shared.associateWith { LeftOut.SHARED_FOLDER },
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
