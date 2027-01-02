package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.romm.NEWEST_LAST
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommTime

/** Whether a save in RomM was made from the one on the device, so that it can take its place unasked. */
internal enum class Line {
    /** Each save tells which one it was made from, down to the one here. */
    PROVEN,

    /** Not all of them tell, but there is one line of saves only. */
    LIKELY,

    /** It wasn't, or nothing tells. */
    UNKNOWN,
}

/**
 * How RomM's save [next] relates to the one that [record] tells of, in an emulator with [layout] that can use the saves
 * of its [family]. This is the only guard for a save that wasn't played since the last sync.
 *
 * A save of an older version of SaveHalla, or whose label got lost, doesn't tell what it was made from. RomM also
 * drops old saves. While all later saves are in one layout, their devices were each asked about the newest one
 * before they sent another, so then the last one counts as made from the one here. Without that one in RomM,
 * only a line whose start RomM dropped too counts: one that starts anew can come after all saves were deleted.
 */
internal fun SlotSaves.lineTo(
    next: RommSave,
    record: GameRecord,
    layout: String,
    family: Set<String>,
): Line {
    val base = base(record)
    val made = record.syncedLayout ?: record.layout ?: layout
    return if (base == null &&
        isLost(next, record, made)
    ) {
        Line.UNKNOWN
    } else {
        line(base, next, base?.emulator ?: made, family)
    }
}

/** As [lineTo], from the row [base], made in the layout [madeIn]. It is null when RomM dropped it. */
internal fun SlotSaves.line(
    base: RommSave?,
    next: RommSave,
    madeIn: String?,
    family: Set<String>,
): Line {
    val reached = if (base != null && NEWEST_LAST.compare(next, base) < 0) false else reaches(next, base)
    val later = all.filter { it.emulator in family && (base == null || NEWEST_LAST.compare(it, base) > 0) }
    return when {
        reached == true -> Line.PROVEN
        reached == false -> Line.UNKNOWN
        next.emulator == madeIn && later.all { it.emulator == madeIn } -> Line.LIKELY
        else -> Line.UNKNOWN
    }
}

/**
 * Whether RomM lacks the save of [record] for another reason than that it dropped it as an old one, such as a backup
 * that it went back to. It drops the oldest of a layout and file extension first, so then no older save [madeIn] it is
 * left. The IDs start again after that, and [next] can have one from before.
 */
private fun SlotSaves.isLost(
    next: RommSave,
    record: GameRecord,
    madeIn: String,
): Boolean {
    val id = record.syncedRow?.id
    val extension = record.syncedRow?.extension
    return (id != null && next.id <= id) ||
        all.any {
            val isOlder = (id != null && it.id < id) || RommTime.isAfter(record.syncedSaveAt, it.updatedAt)
            it.emulator == madeIn && (extension == null || it.extension == extension) && isOlder
        }
}

/**
 * Whether the saves that [at] was made from lead to [base]. Null when that isn't certain: one doesn't tell, or [base]
 * and the start of the line are gone from RomM. A save is made from one with a lower ID, so the line can't come back to
 * [base] from below it.
 */
private tailrec fun SlotSaves.reaches(
    at: RommSave,
    base: RommSave?,
): Boolean? {
    val from = at.madeFrom?.takeIf { it < at.id }
    val parent = all.find { it.id == from }
    return when {
        at.id == base?.id -> true
        base != null && at.id < base.id -> false
        from == null -> if (base == null) false else null
        parent != null -> reaches(parent, base)
        // RomM would have dropped the save here before a later one.
        base != null -> false
        else -> null
    }
}
