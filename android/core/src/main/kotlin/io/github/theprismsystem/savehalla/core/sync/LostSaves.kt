package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.waitsForSource
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.layoutsOf
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/**
 * This plan with the saves uploaded again that [source] has no longer, or not in this [layout]. Unchanged when
 * [source] is null, or the player doesn't back up yet.
 */
internal suspend fun BackupPlan.withLost(
    source: SaveSource?,
    targets: List<GameTarget>,
    records: Map<String, GameRecord>,
    settings: Settings,
    layout: String,
): BackupPlan {
    val deviceId = settings.signedIn?.deviceId?.takeIf { settings.backupStarted }
    return if (source == null || deviceId == null) {
        this
    } else {
        sending(source.lostSaves(targets, this, records, deviceId)).withOwn(targets, records, settings, layout)
    }
}

/**
 * The games of [targets] whose unchanged save [records] has as uploaded, but RomM has no longer, as
 * after RomM was restored from a backup. None when RomM can't be asked, since a later run asks again.
 */
private suspend fun SaveSource.lostSaves(
    targets: List<GameTarget>,
    plan: BackupPlan,
    records: Map<String, GameRecord>,
    deviceId: String,
): List<GameTarget> {
    val changed = plan.collect.map { it.game.path }.toSet()
    val sent =
        targets
            .filter { it.game.path !in changed && !plan.entries[it.game.path].isNullOrEmpty() }
            .mapNotNull { target -> records[target.game.path].forRom(target.romId)?.let { target to it } }
            .filter { (_, record) -> record.slot != null && record.contentHash != null }
            // RomM never had a copy that waits. Its record is of the save before it.
            .filterNot { (_, record) -> record.waitsForSource(changed = false) }
    return try {
        sent.groupBy { it.second.slot.orEmpty() }.flatMap { (slot, games) ->
            val listed = saves(games.map { it.first.romId }.distinct(), slot, deviceId)
            val there = listed.map { it.romId to it.contentHash?.lowercase() }.toSet()
            games
                .filterNot { (target, record) -> target.romId to record.contentHash?.lowercase() in there }
                .map { it.first }
        }
    } catch (e: RommException.Unauthorized) {
        throw e
    } catch (_: RommException) {
        emptyList()
    }
}

/**
 * This plan with the saves uploaded that RomM only has as another emulator's, now that they are no longer kept
 * the same.
 */
private fun BackupPlan.withOwn(
    targets: List<GameTarget>,
    records: Map<String, GameRecord>,
    settings: Settings,
    layout: String,
): BackupPlan =
    sending(
        targets.filter { target ->
            val path = target.game.path
            val synced = records[path].forRom(target.romId)?.syncedLayout
            synced != null &&
                synced !in settings.layoutsOf(path, target.game.platform, layout) &&
                !entries[path].isNullOrEmpty()
        },
    )

/** Notes [profile] on the games in sync whose records are from before the profile was noted. */
internal fun JsonFileStore<SyncRecords>.noteProfile(
    pkg: String,
    targets: List<GameTarget>,
    plan: BackupPlan,
    profile: String,
) {
    val known = read().forPackage(pkg)
    val changed = plan.collect.map { it.game.path }.toSet()
    val old =
        targets.filter { target ->
            val record = known[target.game.path].forRom(target.romId)
            record?.base != null && record.profile == null && target.game.path !in changed
        }
    if (old.isEmpty()) return
    update { all ->
        old.fold(all) { now, target ->
            now.withGame(target.game.path, target.romId, pkg) { it.copy(profile = profile) }
        }
    }
}
