package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncedBase
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.romm.NEWEST_LAST
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.share.SaveFamilies

/**
 * What the shared slot has of one game. [own] are the saves that count as those of the emulator that looks, and
 * [others] the rest. RomM keeps them all in one slot, and "the newest" goes over the layouts.
 */
data class SlotSaves(
    val own: List<RommSave> = emptyList(),
    val others: List<RommSave> = emptyList(),
) {
    val newest: RommSave? get() = own.maxWithOrNull(NEWEST_LAST)

    private val all get() = own + others

    /** The newest of all, whichever emulator made it. */
    val head: RommSave? get() = all.maxWithOrNull(NEWEST_LAST)

    fun holding(hash: String): RommSave? =
        all.filter { it.contentHash.equals(hash, ignoreCase = true) }.maxWithOrNull(NEWEST_LAST)

    private fun holding(base: SyncedBase?): List<RommSave> = all.filter { SyncedBase.of(it) == base }

    /** The save [record] was last synced with, as RomM has it now. */
    fun synced(record: GameRecord?): RommSave? = holding(record?.base).maxWithOrNull(NEWEST_LAST)

    /**
     * Whether the save last synced as [record] tells, and not played since, needs no upload in [layout]. RomM has
     * it, also when that is as another emulator's. Or it only ever had it as that, and has a newer one of the
     * [family] now. An upload would make the old save the newest.
     */
    internal fun needsNo(
        record: GameRecord,
        layout: String,
        family: Set<String>,
    ): Boolean {
        val wasOthers = record.syncedLayout.let { it != null && it != layout }
        return synced(record) != null ||
            (wasOthers && others.any { it.emulator in family && !it.isBefore(record.syncedSaveAt) })
    }

    /**
     * Whether [next] was built on the save that [record] tells of, so that it can take its place unasked. That goes
     * from row to row, in the order RomM got them: the device that made one had an earlier one of the line. A row in
     * another layout than that one counts only when its device keeps the saves of all emulators the same. RomM knows
     * which devices had a save, and not in which emulator, so a device with two playthroughs would pass for one.
     *
     * RomM can have dropped the save here, or not know who made [next]. Then only the layout tells. A row that is older
     * than the save here was moved up again, as versions of SaveHalla before 0.1.0-beta.3 made RomM do.
     */
    internal fun carriesOn(
        next: RommSave,
        record: GameRecord,
        layout: String,
        deviceId: String,
    ): Boolean {
        val base = synced(record)
        if (base == null || next.originDeviceId == null) {
            val here = base?.emulator ?: record.syncedLayout ?: record.layout ?: layout
            return next.emulator == here && (base == null || next.id > base.id)
        }
        val line = mutableListOf(base.copy(syncedBy = base.syncedBy + deviceId))
        all.filter { it.id > base.id && NEWEST_LAST.compare(it, base) > 0 }.sortedWith(NEWEST_LAST).forEach { row ->
            if (line.any { row.isBuiltOn(it) }) line += row
        }
        return line.any { it.id == next.id }
    }

    private fun RommSave.isBuiltOn(earlier: RommSave): Boolean {
        val maker = originDeviceId
        return maker != null && earlier.wasOn(maker) && (isShared || emulator == earlier.emulator)
    }
}

/**
 * This decision about a save that wasn't played since [record] was noted, in an emulator with [layout]. The [slot] has
 * what other emulators and devices made since.
 */
internal fun GameDecision.weighed(
    slot: SlotSaves,
    record: GameRecord,
    layout: String,
    deviceId: String,
): GameDecision {
    val family = SaveFamilies.layoutsWith(layout, target.game.platform.orEmpty())
    val isBehind = save == SyncAction.DOWNLOAD && remoteSave != null
    return when {
        isBehind && !slot.carriesOn(remoteSave, record, layout, deviceId) -> copy(save = SyncAction.CONFLICT)
        save == SyncAction.UPLOAD && slot.needsNo(record, layout, family) ->
            copy(save = SyncAction.NOTHING, remoteSave = slot.synced(record) ?: remoteSave)
        else -> this
    }
}

private fun RommSave.wasOn(device: String): Boolean = originDeviceId == device || device in syncedBy

/** False when either time can't be read. */
internal fun RommSave.isBefore(time: String?): Boolean = time.isAfter(updatedAt)

/** Whether this RomM time is later than [other]. False when either can't be read. */
internal fun String?.isAfter(other: String): Boolean {
    val mine = this?.let(RommTime::epochMs)
    val theirs = RommTime.epochMs(other)
    return mine != null && theirs != null && mine > theirs
}
