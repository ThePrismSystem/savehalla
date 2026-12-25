package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.Conflict
import java.util.Base64

/** Sigil's state for [identity]'s platform in [layout], as sigil last left it. */
fun SyncRecords.sigilStateFor(
    identity: GameIdentity,
    layout: String,
): ByteArray? = sigilState[sigilKey(identity, layout)]?.let { Base64.getDecoder().decode(it) }

/** These records with sigil's new [state] for [identity]'s platform in [layout]. */
fun SyncRecords.withSigilState(
    identity: GameIdentity,
    layout: String,
    state: ByteArray,
): SyncRecords =
    copy(
        sigilState =
            sigilState + (sigilKey(identity, layout) to Base64.getEncoder().encodeToString(state)),
    )

private fun sigilKey(
    identity: GameIdentity,
    layout: String,
) = "${identity.platform}/$layout"

/**
 * This record with [slot]'s state at [sha] on the device and at [remoteHash] in RomM; RomM gives no
 * hash for some states, and then none is kept.
 */
fun GameRecord.withState(
    slot: Int,
    sha: String,
    remoteHash: String?,
): GameRecord =
    copy(
        stateHashes = stateHashes + (slot to sha),
        stateRemoteHashes = remoteHash?.let { stateRemoteHashes + (slot to it) } ?: (stateRemoteHashes - slot),
    )

/** These records with [conflict] waiting for the player, in place of any earlier one for the same save. */
fun SyncRecords.withConflict(conflict: Conflict): SyncRecords = copy(conflicts = conflicts + (conflict.key to conflict))
