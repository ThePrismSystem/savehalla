package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.files.withTemp
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.sync.Redirects

/** How the save on the device compares with RomM's and with the one last synced. */
enum class LocalSave {
    /** It is the same as RomM's. */
    SAME,

    /** It is the one last synced, and RomM's is newer. Only the date of its file changed, as of a card games share. */
    AS_SYNCED,

    /** It is another one, or it can't be told. */
    OTHER,
}

/**
 * Whether [result] is the save this record says was last synced with the slot that two-way sync shares. One synced
 * with another slot, as by a backup, was never compared with what is there. Sigil can't tell that by itself: it keeps
 * one save per game ID, and two game files can have the same one.
 */
internal fun GameRecord?.isOf(result: CollectResult.Collected): Boolean =
    this != null && !putBackHere && copyOf == null && slot == Settings.SHARED_SLOT && contentHash == result.contentHash

/** Whether [target]'s save in [result] is no change to [record], so that [remote] can take its place. */
internal fun BackupPlan.isOlder(
    target: GameTarget,
    record: GameRecord?,
    result: CollectResult.Collected,
    remote: RommSave,
): Boolean =
    record.isOf(result) &&
        target.game.path !in otherProfile &&
        !RommTime.isAfter(record?.syncedSaveAt, remote.updatedAt)

/**
 * Whether the save [hash] is the one that [key]'s emulator last synced for another RomM game than [romId], such as
 * the other disc. Sigil then finds it unchanged, though this game's save in RomM is still an older one.
 */
internal fun SyncRecords.hasForAnother(
    key: GameKey,
    romId: Int,
    hash: String,
): Boolean =
    games[key].forRom(romId)?.contentHash != hash &&
        games.any { (of, record) -> of.pkg == key.pkg && record.romId != romId && record.contentHash == hash }

/**
 * These records after a collect that started from [base] and gave [state], when nothing was uploaded. Sigil restores
 * to a volume that games share only if it's as the last state tells.
 */
internal fun SyncRecords.withVolumeSeen(
    pkg: String,
    target: GameTarget,
    layout: String,
    base: ByteArray?,
    state: ByteArray?,
): SyncRecords {
    val identity = target.game.identity?.takeIf { target.game.platform in SaveLocator.SHARED_VOLUMES }
    return if (identity != null && state != null && sigilStateFor(pkg, identity, layout) contentEquals base) {
        withSigilState(pkg, identity, layout, state)
    } else {
        this
    }
}

/** What sigil finds of [target]'s save now. Nothing is noted. */
internal fun BackupRunner.collected(
    emulator: EmulatorRun,
    target: GameTarget,
    identity: GameIdentity,
): CollectResult =
    environment.tempDir.withTemp("same-${emulator.definition.layout}-${target.romId}") { unit ->
        collector.collect(emulator.collectRequest(target, identity, settings().profiles, records.read()), unit)
    }

/** The hash of [target]'s save as it is now, or null when sigil can't collect it. */
internal fun BackupRunner.hashOf(
    emulator: EmulatorRun,
    target: GameTarget,
): String? =
    target.game.identity
        ?.let { collected(emulator, target, it) as? CollectResult.Collected }
        ?.contentHash

/** When [target]'s save in [files] last changed. Null for a card with saves of other games too. */
internal fun BackupRunner.changedAtMs(
    emulator: EmulatorRun,
    target: GameTarget,
    files: Map<String, FileEntry>,
): Long? = collector.datedFiles(emulator, target, files).changedAtMs()

/** Whether [target] has its save on a card that holds one of another game in this plan too. */
internal fun BackupPlan.isOnSharedCard(target: GameTarget): Boolean =
    entries[target.game.path].orEmpty().keys.any { file ->
        SaveLocator.isSharedVolume(file) ||
            (SaveLocator.isCard(file) && entries.any { (path, files) -> path != target.game.path && file in files })
    }

/** [files], or none when one is a card with saves of other games too: its date is that of the last to save. */
internal fun SaveCollector.datedFiles(
    emulator: EmulatorRun,
    target: GameTarget,
    files: Map<String, FileEntry>,
): Map<String, FileEntry> {
    val redirects =
        Redirects(
            target.game.identity
                ?.let(emulator::redirectsFor)
                .orEmpty(),
        )
    val owners = { path: String ->
        cardIds(emulator.definition.layout, emulator.saveRoot, redirects.real(emulator.saveRoot, path)).size
    }
    val isShared = { path: String ->
        SaveLocator.isSharedVolume(path) || (SaveLocator.isCard(path) && owners(path) > 1)
    }
    return if (files.keys.any(isShared)) emptyMap() else files
}
