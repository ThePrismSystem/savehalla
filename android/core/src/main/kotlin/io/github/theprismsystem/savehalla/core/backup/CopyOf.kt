package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.Serializable

/**
 * The save on the device is a copy of the one with [hash] in the emulator [pkg], which hadn't sent it yet. That
 * emulator's save in RomM was [before], and the copy has the hash [here]. While this is on a record, and its files
 * are as they were, the save takes no part in a sync: the other emulator sends it for both.
 */
@Serializable
data class CopyOf(
    val pkg: String,
    val hash: String,
    val before: String?,
    val here: String,
    /** The first sync that left the save to the other emulator. */
    val sinceMs: Long? = null,
    /** The other emulator didn't send it in time, so this one does, unless the other still comes first. */
    val isOverdue: Boolean = false,
    /** RomM's ID for the save that [before] is of, when RomM had no hash for it. */
    val beforeId: Int? = null,
    /**
     * Whether [before] and [beforeId] tell all there is. Version 0.1.0-beta.1 noted no ID, so without a hash its
     * records don't say whether the other emulator had synced at all.
     */
    val isBaseKnown: Boolean = false,
) {
    /** Whether [theirs], what the other emulator synced last, is a later save than the one before this copy. */
    internal fun isAfter(theirs: GameRecord): Boolean =
        if (isBaseKnown) theirs.base != SyncedBase.of(before, beforeId) else theirs.contentHash != before
}

/** The save in this record's files waits for another emulator to send it, unless it [changed] since. */
internal fun GameRecord?.waitsForSource(changed: Boolean): Boolean = this?.copyOf?.isOverdue == false && !changed

/** What a copy of the save with [hash] that [pkg] has is a copy of. A copy that waits itself names its own source. */
internal fun SyncRecords.sourceOf(
    pkg: String,
    path: String,
    hash: String,
    here: String,
): CopyOf {
    val record = game(pkg, path)
    return record?.copyOf?.takeIf { it.here == hash }?.copy(here = here, sinceMs = null, isOverdue = false)
        ?: CopyOf(pkg, hash, record?.contentHash, here, beforeId = record?.pulledSaveId, isBaseKnown = true)
}

/**
 * These records with each copy [pkg] has settled that needs no more waiting:
 * - Its source sent it, so RomM has it for both.
 * - Its source synced another save since. The copy is older than that one, and never goes up.
 * - Its source won't send it, or hasn't for an hour. This emulator then does.
 */
fun SyncRecords.withCopiesSettled(
    pkg: String,
    settings: Settings,
    now: () -> Long,
): SyncRecords {
    val settled =
        games
            .filterKeys { it.pkg == pkg }
            .mapNotNull { (key, record) ->
                record.copyOf?.let { key to record.settledCopy(it, game(it.pkg, key.path), settings, key.path, now) }
            }.toMap()
    return if (settled.isEmpty()) this else copy(games = games + settled)
}

/** With the save of [key] sent as [hash], the emulators that wait for the same save wait for this one. */
internal fun SyncRecords.withSender(
    key: GameKey,
    hash: String,
): SyncRecords {
    val sender = games[key]
    val copy = sender?.copyOf?.takeIf { it.here == hash } ?: return this
    return copy(
        games =
            games.mapValues { (other, record) ->
                val waits =
                    record.copyOf?.takeIf {
                        other.path == key.path && it.pkg == copy.pkg && it.hash == copy.hash
                    }
                if (waits == null || other == key) {
                    record
                } else {
                    val next = waits.copy(pkg = key.pkg, hash = hash, isBaseKnown = true)
                    record.copy(copyOf = next.copy(before = sender.contentHash, beforeId = sender.pulledSaveId))
                }
            },
    )
}

/** Whether the save of [key], collected with [hash], is a copy that needs no upload any more. */
internal fun JsonFileStore<SyncRecords>.settledCopy(
    key: GameKey,
    hash: String,
    settings: Settings,
    now: () -> Long,
): Boolean {
    if (read().games[key]?.copyOf?.here != hash) return false
    val settled = update { it.withCopiesSettled(key.pkg, settings, now) }.games.getValue(key)
    return settled.copyOf == null && !settled.putBackHere
}

private fun GameRecord.settledCopy(
    copy: CopyOf,
    source: GameRecord?,
    settings: Settings,
    path: String,
    now: () -> Long,
): GameRecord {
    val theirs = source.forRom(romId) ?: GameRecord(romId)
    val sent = SyncedAs.of(theirs)?.takeIf { theirs.contentHash == copy.hash || copy.isAfter(theirs) }
    // In two-way sync the emulators share RomM's save, also when they are no longer kept the same.
    val isShared = settings.sameSaves.keeps(path) || (sent != null && settings.mode == SyncMode.TWO_WAY)
    return when {
        !isShared -> copy(copyOf = null, putBackHere = true)
        sent != null -> settledWith(copy, sent, theirs.uploadedAtMs, settings.mode)
        copy.isOverdue -> this
        !settings.backsUp(copy.pkg) || copy.isOver(now) ->
            copy(copyOf = copy.copy(isOverdue = true), putBackHere = true)
        else -> copy(copyOf = copy.copy(sinceMs = copy.sinceMs ?: now()))
    }
}

private fun GameRecord.settledWith(
    copy: CopyOf,
    sent: SyncedAs,
    sentAtMs: Long?,
    mode: SyncMode,
): GameRecord {
    val isIt = sent.base == SyncedBase.Hash(copy.hash)
    return syncedWith(SyncedBase.Hash(copy.hash), sent.slot, sent.updatedAt, sent.layout, sent.row).copy(
        uploadedAtMs = sentAtMs ?: uploadedAtMs,
        // Back up only looks for a slot that has this very save, and there is none.
        slot = sent.slot.takeIf { isIt || mode == SyncMode.TWO_WAY },
        putBackHere = false,
    )
}

/** Whether the hour is over. A clock that was put back gives a time before the first sync. */
private fun CopyOf.isOver(now: () -> Long): Boolean = sinceMs != null && now() - sinceMs !in 0 until WAIT_MS

private const val WAIT_MS = 3_600_000L
