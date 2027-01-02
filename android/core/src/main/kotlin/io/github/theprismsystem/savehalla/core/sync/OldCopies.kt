package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.StateTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.forRom

/**
 * This plan without the saves and states of another folder than the one last synced that are older than
 * what was. Backup only sends whatever changed and asks nothing, and RomM keeps one copy of a state.
 */
internal fun BackupPlan.withoutOld(
    run: EmulatorRun,
    records: Map<String, GameRecord>,
): BackupPlan =
    copy(
        collect =
            collect.filterNot { target ->
                val record = records[target.game.path].forRom(target.romId)
                val files = entries[target.game.path].orEmpty()
                record != null &&
                    record.saveFolders.isNotEmpty() &&
                    run.foldersOf(target, files.keys).none { it in record.saveFolders } &&
                    isNotAfter(files.changedAtMs(), record.inRommAtMs)
            },
        states = states.filterNot { isOld(it, run, records) },
    )

/**
 * What of this plan goes up in two-way sync while it can't be weighed against what RomM has. States wait: RomM
 * keeps one per name, and a newer one there would be lost. So do the saves that the player is asked about. RomM
 * would refuse them, which takes away the question's details and the player's answer.
 */
internal fun BackupPlan.unweighed(
    run: EmulatorRun,
    records: SyncRecords,
): BackupPlan {
    val asked =
        records.conflicts.keys
            .filter { it.statePath == null && it.game.pkg == run.pkg }
            .map { it.game.path }
    val kept = withoutOld(run, records.forPackage(run.pkg))
    return kept.copy(collect = kept.collect.filter { it.game.path !in asked }, states = emptyList())
}

/** The path of a state can change with its folder, so it goes by its file name, as in RomM. */
private fun isOld(
    state: StateTarget,
    run: EmulatorRun,
    records: Map<String, GameRecord>,
): Boolean {
    val record = records[state.target.game.path].forRom(state.target.romId) ?: return false
    val known = record.states[state.path]
    val isHere = known != null && !run.isElsewhere(state.path, known)
    val name = state.path.substringAfterLast('/')
    val synced = record.states.keys.filter { it.substringAfterLast('/') == name }
    return !isHere && isNotAfter(state.entry.mtimeMs, synced.mapNotNull { record.snapshot[it]?.mtimeMs }.maxOrNull())
}

private fun isNotAfter(
    here: Long?,
    synced: Long?,
): Boolean = here != null && synced != null && here <= synced
