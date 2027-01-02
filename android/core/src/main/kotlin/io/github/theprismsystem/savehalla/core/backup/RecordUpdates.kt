package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.romm.RommState
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.sync.Conflict
import java.util.Base64

/**
 * Sigil's state for [identity]'s platform in [layout], as it last left it for [pkg]. Until it leaves a new
 * one, the state alpha.2 shared between packages counts for each package that has synced a game. So does the one that
 * beta.1 kept for all GameCube games, for a game without its own.
 */
fun SyncRecords.sigilStateFor(
    pkg: String,
    identity: GameIdentity,
    layout: String,
): ByteArray? {
    val key = SigilStateKey.of(pkg, identity, layout)
    val ofAll = key.copy(saveId = null).takeIf { layout !in DefinitionLoader.packed }
    val shared = ofAll?.copy(pkg = "")?.takeIf { games.keys.any { it.pkg == pkg } }
    return listOfNotNull(
        key,
        ofAll,
        shared,
    ).firstNotNullOfOrNull(sigilState::get)?.let { Base64.getDecoder().decode(it) }
}

/**
 * Whether the state kept for [identity]'s own save was lost while [record] still tells what was last
 * synced. Earlier versions kept one state for all games of a layout that needs one for each.
 */
internal fun SyncRecords.lostState(
    pkg: String,
    identity: GameIdentity,
    layout: String,
    record: GameRecord?,
): Boolean {
    val key = SigilStateKey.of(pkg, identity, layout)
    return key.saveId != null && key !in sigilState && record?.base != null
}

/** These records with sigil's new [state] for [identity]'s platform in [layout], as [pkg] keeps it. */
fun SyncRecords.withSigilState(
    pkg: String,
    identity: GameIdentity,
    layout: String,
    state: ByteArray,
): SyncRecords =
    copy(
        sigilState =
            sigilState + (SigilStateKey.of(pkg, identity, layout) to Base64.getEncoder().encodeToString(state)),
    )

internal fun GameRecord.syncedWith(save: SyncedAs): GameRecord =
    syncedWith(save.base, save.slot, save.updatedAt, save.layout, save.row)

/** This record with the state at [path] as [state] on both sides. */
fun GameRecord.withState(
    path: String,
    state: StateRecord,
): GameRecord = copy(states = states + (path to state))

/** What to note of the state in [slot] with the hash [sha256] in [folder], once it's the same as this one. */
internal fun RommState.recordOf(
    slot: Int,
    sha256: String,
    folder: String,
) = StateRecord(slot, sha256, version, folder, RommTime.epochMs(updatedAt))

/** These records with [state], as it is on the device, the same as [remote], and nothing left to ask about it. */
internal fun SyncRecords.withSyncedState(
    pkg: String,
    state: StateTarget,
    remote: RommState,
    folder: String,
): SyncRecords {
    val path = state.target.game.path
    return withGame(path, state.target.romId, pkg) {
        it.withState(state.path, remote.recordOf(state.slot, state.sha256, folder)).copy(
            snapshot = it.snapshot + (state.path to state.entry),
            errors = it.errors.stateSynced(state.path),
        )
    }.settled(ConflictKey(GameKey(pkg, path), state.path))
}

/**
 * These records with [conflict] waiting for the player, in place of any earlier one for the same
 * save and any answer to it.
 */
fun SyncRecords.withConflict(conflict: Conflict): SyncRecords =
    copy(conflicts = conflicts + (conflict.key to conflict), answers = answers - conflict.key)

/** These records with nothing left to ask about [key]'s save or state, which is now the same on both sides. */
internal fun SyncRecords.settled(key: ConflictKey): SyncRecords =
    copy(
        conflicts = conflicts - key,
        answers =
            answers - key,
    )
