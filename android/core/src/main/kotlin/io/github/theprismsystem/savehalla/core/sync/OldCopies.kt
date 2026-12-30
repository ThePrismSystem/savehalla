package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.StateTarget
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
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
                    isNotAfter(files.changedAtMs(), record.uploadedAtMs)
            },
        states = states.filterNot { isOld(it, run, records) },
    )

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
