package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.sync.Conflict
import java.util.Base64

/**
 * Sigil's state for [identity]'s platform in [layout], as it last left it for [pkg]. Until it leaves a new
 * one, the state alpha.2 shared between packages counts for each package that has synced a game.
 */
fun SyncRecords.sigilStateFor(
    pkg: String,
    identity: GameIdentity,
    layout: String,
): ByteArray? {
    val key = SigilStateKey.of(pkg, identity, layout)
    val shared = key.copy(pkg = "").takeIf { key.saveId == null && games.keys.any { it.pkg == pkg } }
    return (sigilState[key] ?: shared?.let(sigilState::get))?.let { Base64.getDecoder().decode(it) }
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

/** This record with the state at [path] as [state] on both sides. */
fun GameRecord.withState(
    path: String,
    state: StateRecord,
): GameRecord = copy(states = states + (path to state))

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
