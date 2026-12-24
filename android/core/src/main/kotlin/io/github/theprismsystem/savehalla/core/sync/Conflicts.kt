package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.recordKey
import kotlinx.serialization.Serializable

/**
 * A save, or a state when [slot] is set, that changed on the device and in RomM since they last
 * matched. What RomM has is as the last list showed it; a refused upload knows nothing of it.
 */
@Serializable
data class Conflict(
    val path: String,
    val romId: Int,
    val pkg: String,
    val slot: Int? = null,
    val remoteId: Int? = null,
    val remoteUpdatedAt: String? = null,
    val remoteDevice: String? = null,
    val localChangedAtMs: Long? = null,
) {
    val key: String get() = Conflicts.key(pkg, path, slot)

    fun withRemote(
        id: Int,
        updatedAt: String,
        device: String?,
    ) = copy(remoteId = id, remoteUpdatedAt = updatedAt, remoteDevice = device)
}

enum class Choice { KEEP_ROMM, KEEP_DEVICE }

object Conflicts {
    /** [pkg]'s conflict over the game at [path]: its save, or the state in [slot]. */
    fun key(
        pkg: String,
        path: String,
        slot: Int?,
    ): String = recordKey(pkg, path).let { if (slot == null) it else "$it#$slot" }

    /** Stores the player's [choice] for the next sync and takes the conflict off the list. */
    fun answer(
        records: SyncRecords,
        key: String,
        choice: Choice,
    ): SyncRecords =
        if (key !in records.conflicts) {
            records
        } else {
            records.copy(conflicts = records.conflicts - key, answers = records.answers + (key to choice))
        }
}
