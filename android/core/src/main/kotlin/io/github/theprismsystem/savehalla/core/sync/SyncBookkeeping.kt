package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.stateSlot
import io.github.theprismsystem.savehalla.core.backup.withStatesByFile
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition

/**
 * These records with the profiles to pick from when [outcome] asks for one. A finished run had no need
 * to ask, so the choices go, unless the player [picked] among them and may want another.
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

/** Drops what was recorded of a set's later discs when each synced by itself; they go with the first now. */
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
