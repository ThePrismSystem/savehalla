package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.StateTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedBase
import io.github.theprismsystem.savehalla.core.backup.SyncedRow
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.withConflict
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.MadeFrom
import io.github.theprismsystem.savehalla.core.romm.NEWEST_LAST
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore

/** What the shared slot says of a save that is about to go up. */
internal sealed interface SlotNow {
    /**
     * It goes up, as one [madeFrom] a save that RomM still has. When RomM [hasContent] already, it would move that old
     * row to the top in place of a new one.
     */
    data class Free(
        val hasContent: Boolean,
        val madeFrom: MadeFrom?,
    ) : SlotNow

    /** RomM has it as [save], so there is nothing to send. */
    data class Has(
        val save: RommSave,
    ) : SlotNow

    /** [save] came since the run was decided, and the player hasn't weighed it. */
    data class Taken(
        val save: RommSave,
    ) : SlotNow
}

/** A save to send, with the [hash] and made [from] RomM's. [isKept] says that the player chose it over that one. */
internal class Made(
    val hash: String,
    val from: SyncedRow?,
    val isKept: Boolean,
)

/**
 * Looks at RomM once more right before each upload of a two-way sync. A run decides over one list, and can take
 * hours to send everything. Meanwhile another device, or another emulator on this one, can send a save of the same
 * game. RomM doesn't refuse the upload then when this device made that save, and it never refuses a state.
 *
 * [listed] is what the run was decided over, or null when RomM wasn't asked.
 */
class LastLook internal constructor(
    private val source: SaveSource,
    private val deviceId: String,
    private val listed: RemoteView?,
    private val viewOf: (List<RommSave>, List<RommState>) -> RemoteView,
) {
    /** Looks for the save [made] of [target]. */
    internal suspend fun at(
        target: GameTarget,
        record: GameRecord?,
        made: Made,
    ): SlotNow {
        val rows = rowsOf(target.romId) ?: return SlotNow.Free(hasContent = false, madeFrom = null)
        val slot = viewOf(rows, emptyList()).slots[target.romId] ?: SlotSaves()
        val news = slot.newest?.takeUnless { isKnown(it, record) }
        val same = slot.holding(made.hash)
        return when {
            same != null && slot.isOnTop(same, record, made.isKept) -> SlotNow.Has(same)
            news != null -> SlotNow.Taken(news)
            else -> {
                val from = slot.all.find { made.from?.isOf(it) == true }
                SlotNow.Free(same != null, from?.let { MadeFrom(it.id, slot.all.maxOf { row -> row.id }) })
            }
        }
    }

    /**
     * Whether RomM needs no new row for a save it has as [same]. One that the player chose has to be above all others,
     * and one put back on purpose above the later save that it replaced here. Without a save of its own in RomM, an
     * emulator has the other's.
     */
    private fun SlotSaves.isOnTop(
        same: RommSave,
        record: GameRecord?,
        isKept: Boolean,
    ): Boolean {
        val replaced = base(record)
        val isCurrent = replaced == null || NEWEST_LAST.compare(same, replaced) >= 0
        return if (isKept) same == head else isCurrent && (same == newest || own.isEmpty())
    }

    /** Null when RomM won't list its saves at all. A run that wasn't decided over them still backs up then. */
    private suspend fun rowsOf(romId: Int): List<RommSave>? =
        try {
            source.saves(listOf(romId), Settings.SHARED_SLOT, deviceId)
        } catch (e: RommException.Unauthorized) {
            throw e
        } catch (e: RommException) {
            if (listed != null || e.retryable) throw e
            null
        }

    /** Whether the run was decided with [save] in view, or it's no later than the one last synced. */
    private fun isKnown(
        save: RommSave,
        record: GameRecord?,
    ): Boolean {
        val slot = listed?.slots?.get(save.romId)
        val wasListed = (slot?.own.orEmpty() + slot?.others.orEmpty()).any { it.isAsIn(save) }
        val synced = record?.takeIf { it.slot == Settings.SHARED_SLOT }
        return wasListed || SyncedBase.of(save) == synced?.base || save.isBefore(synced?.syncedSaveAt)
    }

    private fun RommSave.isAsIn(other: RommSave) = id == other.id && updatedAt == other.updatedAt

    /** The states of the game looked at last. All of its states go up in one turn, so one look does for them. */
    private var states: Pair<Int, List<RommState>>? = null

    private suspend fun statesOf(romId: Int): List<RommState> =
        viewOf(emptyList(), source.states(listOf(romId))).states[romId].orEmpty()

    /** RomM's version of [state] when it's another one than the run was decided over. */
    internal suspend fun newer(state: StateTarget): RommState? {
        val romId = state.target.romId
        val seen = states?.takeIf { it.first == romId } ?: (romId to statesOf(romId))
        states = seen
        val name = state.path.substringAfterLast('/')
        val before = listed?.states?.get(romId)?.find { it.fileName == name }
        return seen.second.find { it.fileName == name }?.takeIf { it.version != before?.version }
    }
}

/** Keeps a look and the upload after it together, for one game of a device at a time. Nothing waits for more inside. */
private val turns = EmulatorLocks()

internal suspend fun <T> inTurn(
    deviceId: String,
    romId: Int,
    block: suspend () -> T,
): T = turns.alone("$deviceId $romId", block)

/** Asks the player about [save], which came to RomM before the save of [target] in [local] could. */
internal fun JsonFileStore<SyncRecords>.noteTaken(
    pkg: String,
    target: GameTarget,
    save: RommSave,
    local: Map<String, FileEntry>,
) {
    val path = target.game.path
    val conflict = Conflict(path, target.romId, pkg, localChangedAtMs = local.changedAtMs(), local = local)
    update { it.withConflict(conflict.withRemote(save)) }
}

/** As that, about RomM's [newer] version of [state]. */
internal fun JsonFileStore<SyncRecords>.noteTaken(
    pkg: String,
    state: StateTarget,
    newer: RommState,
) {
    val conflict =
        Conflict(
            state.target.game.path,
            state.target.romId,
            pkg,
            slot = state.slot,
            localChangedAtMs = state.entry.mtimeMs,
            local = mapOf(state.path to state.entry),
            statePath = state.path,
        )
    update { it.withConflict(conflict.withRemote(newer)) }
}
