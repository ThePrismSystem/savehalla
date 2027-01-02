package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.PathTemplate
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.launch.LaunchGlances
import io.github.theprismsystem.savehalla.core.romm.RommException
import java.io.IOException

/**
 * [EmulatorSync.glance] for the launch check. It notes which saves are missing before it asks RomM anything, as RomM
 * can be out of reach and the game can make a new save now. RomM can have a save since the last sync of a game that
 * this device has none of. Only then it looks a second time, for that game too.
 */
suspend fun EmulatorSync.launchGlance(
    pkg: String,
    access: SaveRootAccess,
): LaunchGlances {
    val first = glance(pkg, access).also { noteMissing(pkg, it) }
    val before = catalog.saved
    catalog.refreshSaved(states = false)
    return if (catalog.saved == before) first else glance(pkg, access)
}

private fun EmulatorSync.noteMissing(
    pkg: String,
    glances: LaunchGlances,
) = glances.seen.forEach { stores.records.noteMissing(pkg, it.targets, it.plan) }

/**
 * Runs the sync [block] of [pkg]. When RomM stops it, this looks which saves are missing in all folders of the
 * emulator, as the block may not have reached some of them.
 */
internal suspend fun EmulatorSync.notingMissing(
    pkg: String,
    access: SaveRootAccess,
    runner: EmulatorSync.Runners,
    block: suspend () -> SyncResult,
): SyncResult {
    val result =
        try {
            block()
        } catch (e: RommException) {
            lookForMissing(pkg, access, runner)
            throw e
        }
    val outcome = (result as? SyncResult.Ran)?.outcome
    if (outcome is BackupOutcome.Retry || outcome is BackupOutcome.SignedOut) lookForMissing(pkg, access, runner)
    return result
}

private suspend fun EmulatorSync.lookForMissing(
    pkg: String,
    access: SaveRootAccess,
    runner: EmulatorSync.Runners,
) {
    val twoWay = runner.twoWay?.takeIf { stores.settings.read().pullsFor(pkg) } ?: return
    try {
        // A game that runs can be writing its save.
        if (twoWay.running(pkg)) return
        val glances = glance(pkg, access)
        noteMissing(pkg, glances)
        glances.seen.forEach { runner.backup.look.noteNone(it.run, it.plan) }
    } catch (_: IOException) {
        // The run already tells what went wrong, and the next one looks again.
    }
}

/**
 * The save root of [definition]'s emulator. When the one of the last sync is gone, as after the emulator was
 * uninstalled, this first notes that the saves in it are missing.
 */
internal suspend fun SyncStores.foundRoot(
    definition: EmulatorDefinition,
    pkg: String,
    access: SaveRootAccess,
): FoundRoot? {
    val found =
        try {
            access.saveRoot(definition, pkg)
        } catch (e: HelperUnavailable) {
            throw e
        } catch (e: IOException) {
            noteRootGone(pkg, access)
            throw e
        }
    if (found?.path != records.read().saveRoots[pkg]) noteRootGone(pkg, access)
    return found
}

private suspend fun SyncStores.noteRootGone(
    pkg: String,
    access: SaveRootAccess,
) {
    val known = records.read()
    val root = known.saveRoots[pkg]?.takeIf { access.isGone(it) } ?: return
    val isBelow = { folder: String -> folder == root || folder.startsWith("$root/") }
    val games = known.games.filterKeys { it.pkg == pkg }
    val elsewhere =
        games.values
            .flatMap { it.saveFolders }
            .distinct()
            .filterNot(isBelow)
    val gone = elsewhere.filter { access.isGone(it) }.toSet()
    val isMissing = { game: GameRecord -> game.saveFolders.all { isBelow(it) || it in gone } }
    val missing = games.filterValues(isMissing).keys
    records.update { all ->
        all.copy(
            games = all.games.mapValues { (key, game) -> if (key in missing) game.withoutSave() else game },
            answers = all.answers - missing.map { ConflictKey(it) }.toSet(),
        )
    }
}

private fun GameRecord.withoutSave() = if (base == null) this else copy(saveMissing = true)

/** Whether nothing is at [path] any more. That isn't known while the storage it was on is out. */
private suspend fun SaveRootAccess.isGone(path: String): Boolean {
    val isOut =
        missingCard(path) != null || (path.startsWith("${PathTemplate.SHARED}/") && !exists(PathTemplate.SHARED))
    return !isOut && !exists(path)
}
