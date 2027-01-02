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
     * Whether [next] carries on the save that [record] tells of, so that it can take its place unasked. It does in
     * the same layout, and in another one when the device it's from had that save. RomM can also have moved an old
     * save up again, as versions of SaveHalla before 0.1.0-beta.3 made it do.
     */
    internal fun carriesOn(
        next: RommSave,
        record: GameRecord,
        layout: String,
        deviceId: String,
    ): Boolean {
        val before = holding(record.base)
        val layouts =
            before.map { it.emulator }.ifEmpty { listOf(record.syncedLayout ?: record.layout ?: layout) }
        val isKnown = next.originDeviceId == deviceId || before.any { next.originDeviceId in it.syncedBy }
        return before.none { it.id > next.id } &&
            (next.emulator in layouts || (before.isNotEmpty() && isKnown && !next.isSeparate))
    }

    /**
     * The newest save of another emulator of the [family] that this device never had, when it's later than what this
     * emulator has in RomM, as [record] tells. It can be the player's progress. It isn't when its device keeps the
     * emulators apart. Nor when this emulator's saves went over that one's before, and its device never took any of
     * them: the two are different playthroughs.
     */
    internal fun unseen(
        record: GameRecord?,
        family: Set<String>,
        deviceId: String,
    ): RommSave? {
        val last = (own + holding(record?.base)).maxWithOrNull(NEWEST_LAST)
        return others
            .filter { it.emulator in family && !it.isSeparate && !it.wasOn(deviceId) }
            .filter { last == null || NEWEST_LAST.compare(it, last) > 0 }
            .filterNot(::isOtherPlaythrough)
            .maxWithOrNull(NEWEST_LAST)
    }

    private fun isOtherPlaythrough(theirs: RommSave): Boolean {
        val line = others.filter { it.originDeviceId == theirs.originDeviceId && it.emulator == theirs.emulator }
        val wasPassed = newest?.let { ours -> line.any { NEWEST_LAST.compare(it, ours) < 0 } } == true
        return wasPassed && theirs.originDeviceId?.let { maker -> own.none { it.wasOn(maker) } } == true
    }
}

/**
 * This decision about a save on the device of an emulator with [layout], weighed against the saves in the [slot] that
 * other emulators and devices made. [idle] is its [record] when the save wasn't played since that was noted.
 */
internal fun GameDecision.weighed(
    slot: SlotSaves,
    record: GameRecord?,
    idle: GameRecord?,
    layout: String,
    deviceId: String,
): GameDecision {
    val family = SaveFamilies.layoutsWith(layout, target.game.platform.orEmpty())
    val unseen = slot.unseen(record, family, deviceId)
    return when {
        idle == null -> if (unseen != null && save in SENT) asking(unseen) else this
        save == SyncAction.DOWNLOAD && remoteSave != null ->
            if (slot.carriesOn(remoteSave, idle, layout, deviceId)) this else asking(remoteSave)
        save == SyncAction.CONFLICT -> this
        unseen != null && slot.carriesOn(unseen, idle, layout, deviceId) ->
            copy(save = SyncAction.NOTHING, remoteSave = unseen, isOffer = true)
        save == SyncAction.UPLOAD -> sentAgain(unseen, slot.synced(idle), slot.needsNo(idle, layout, family))
        else -> this
    }
}

/** What becomes of a save that wasn't played, and that this emulator has no row for. RomM can have it as [inRomm]. */
private fun GameDecision.sentAgain(
    unseen: RommSave?,
    inRomm: RommSave?,
    isNeedless: Boolean,
) = when {
    isNeedless -> copy(save = SyncAction.NOTHING, remoteSave = inRomm ?: remoteSave)
    // RomM lost the save, and has progress of another device.
    unseen != null -> asking(unseen)
    else -> this
}

private fun GameDecision.asking(about: RommSave) = copy(save = SyncAction.CONFLICT, remoteSave = about)

/** What sends the save, now or after an answer. */
private val SENT = setOf(SyncAction.UPLOAD, SyncAction.CONFLICT)

private fun RommSave.wasOn(device: String): Boolean = originDeviceId == device || device in syncedBy

/** False when either time can't be read. */
internal fun RommSave.isBefore(time: String?): Boolean = time.isAfter(updatedAt)

/** Whether this RomM time is later than [other]. False when either can't be read. */
internal fun String?.isAfter(other: String): Boolean {
    val mine = this?.let(RommTime::epochMs)
    val theirs = RommTime.epochMs(other)
    return mine != null && theirs != null && mine > theirs
}
