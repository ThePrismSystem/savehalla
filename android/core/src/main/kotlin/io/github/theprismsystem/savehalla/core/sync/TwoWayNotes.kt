package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedBase
import io.github.theprismsystem.savehalla.core.backup.SyncedRow
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.holdsSave
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * Notes which synced games of [pkg] have no save on the device now. The next save of such a game is a
 * new one, so it must not replace RomM's without a question. A save that is back as it was is no
 * longer missing. An answer that keeps a save counts no longer once that is gone, or when sigil had found none.
 */
fun JsonFileStore<SyncRecords>.noteMissing(
    pkg: String,
    targets: List<GameTarget>,
    plan: BackupPlan,
) {
    val known = read().forPackage(pkg)
    val changed = plan.collect.map { it.game.path }.toSet()
    change(pkg, targets) { target ->
        val path = target.game.path
        val record = known[path].forRom(target.romId)?.takeIf { it.base != null }
        when {
            record == null -> null
            !plan.holdsSave(path) -> record.copy(saveMissing = true)
            path !in changed -> record.copy(saveMissing = false)
            else -> null
        }?.takeIf { it != record }?.let { next -> { now: GameRecord -> now.copy(saveMissing = next.saveMissing) } }
    }
    update { all ->
        val keys = targets.map { GameKey(pkg, it.game.path) }
        val none = keys.filter { !plan.holdsSave(it.path) || it in all.withoutSave }.map { ConflictKey(it) }.toSet()
        all.copy(answers = all.answers.filterNot { (key, it) -> key in none && it.choice == Choice.KEEP_DEVICE })
    }
}

/**
 * Completes the records of the saves in sync that lack the save's folder, as those of earlier versions do. RomM can
 * also have got the same save once more, from another device or emulator. That one then counts as the save here.
 */
internal fun JsonFileStore<SyncRecords>.noteInSync(
    input: TwoWayInput,
    steps: List<TwoWayStep>,
) {
    val run = input.pass.run
    val known = read()
    val inSync =
        steps
            .filter {
                it.save == SyncAction.NOTHING && it.decision.save == SyncAction.NOTHING
            }.associateBy { it.path }
    change(run.pkg, inSync.values.map { it.decision.target }) { target ->
        val remote = inSync.getValue(target.game.path).decision.remoteSave
        val record = known.game(run.pkg, target.game.path).forRom(target.romId)
        val row = remote?.let(SyncedRow::of)
        val lacking = record?.syncedRow != row || record?.syncedSaveAt == null || record.saveFolders.isEmpty()
        if (remote == null || record?.base != SyncedBase.of(remote) || !lacking) {
            null
        } else {
            { now ->
                now.copy(
                    syncedSaveAt = remote.updatedAt,
                    syncedLayout = remote.emulator,
                    syncedRow = row,
                    saveFolders = now.saveFolders.ifEmpty { run.foldersOf(target, input.saveEntries(target).keys) },
                )
            }
        }
    }
}

/** Applies the change [of] gives for each of [targets] in one write. */
private fun JsonFileStore<SyncRecords>.change(
    pkg: String,
    targets: List<GameTarget>,
    of: (GameTarget) -> ((GameRecord) -> GameRecord)?,
) {
    val changes = targets.mapNotNull { target -> of(target)?.let { target to it } }
    update { all ->
        changes.fold(all) { now, (target, next) -> now.withGame(target.game.path, target.romId, pkg, next) }
    }
}
