package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncedBase
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.romm.NEWEST_LAST
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime

/**
 * What the shared slot has of one game. [own] are the saves that count as those of the emulator that looks, and
 * [others] the rest. RomM keeps them all in one slot, and "the newest" goes over the layouts.
 */
data class SlotSaves(
    val own: List<RommSave> = emptyList(),
    val others: List<RommSave> = emptyList(),
) {
    val newest: RommSave? get() = own.maxWithOrNull(NEWEST_LAST)

    internal val all: List<RommSave> get() = own + others

    /** The newest of all, whichever emulator made it. */
    val head: RommSave? get() = all.maxWithOrNull(NEWEST_LAST)

    fun holding(hash: String): RommSave? =
        all.filter { it.contentHash.equals(hash, ignoreCase = true) }.maxWithOrNull(NEWEST_LAST)

    private fun holding(base: SyncedBase?): List<RommSave> = all.filter { SyncedBase.of(it) == base }

    /** The newest save in RomM with the content that [record] was last synced with. */
    fun synced(record: GameRecord?): RommSave? = holding(record?.base).maxWithOrNull(NEWEST_LAST)

    /**
     * RomM's own row of the save [record] was last synced with. Older records tell it by its content and time. If the
     * time is no longer right, the first save with that content is the one that all others can come from.
     */
    fun base(record: GameRecord?): RommSave? {
        val row = record?.syncedRow ?: return first(holding(record?.base), record?.syncedSaveAt)
        return all.find(row::isOf)
    }

    /** As [base], when that has the content that [record] tells of. The row of a copy can be that of a later save. */
    internal fun parent(record: GameRecord): RommSave? = base(record)?.takeIf { SyncedBase.of(it) == record.base }

    private fun first(
        rows: List<RommSave>,
        syncedAt: String?,
    ): RommSave? = rows.find { it.updatedAt == syncedAt } ?: rows.minByOrNull { it.id }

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
}

/** False when either time can't be read. */
internal fun RommSave.isBefore(time: String?): Boolean = time.isAfter(updatedAt)

/** Whether this RomM time is later than [other]. False when either can't be read. */
internal fun String?.isAfter(other: String): Boolean {
    val mine = this?.let(RommTime::epochMs)
    val theirs = RommTime.epochMs(other)
    return mine != null && theirs != null && mine > theirs
}
