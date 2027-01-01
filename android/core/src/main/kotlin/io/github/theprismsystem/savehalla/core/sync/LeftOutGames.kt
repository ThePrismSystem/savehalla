package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup

/** The games left out with [reasons], by path, in place of what was noted for [pkg] before. */
internal fun SyncRecords.leftOutIn(
    pkg: String,
    reasons: Map<String, LeftOut>,
): Map<GameKey, LeftOut> = leftOut.filterKeys { it.pkg != pkg } + reasons.mapKeys { GameKey(pkg, it.key) }

/** Notes the matched games of [pkg]'s that can't be backed up: without an ID, or with a [shared] save folder. */
internal fun SyncStores.noteLeftOut(
    pkg: String,
    targets: List<GameTarget>,
    shared: Set<String>,
) {
    val known = records.read()
    val now =
        known.leftOutIn(
            pkg,
            targets.filter { it.game.identity == null }.associate { it.game.path to LeftOut.NO_ID } +
                shared.associateWith { LeftOut.SHARED_FOLDER },
        )
    if (now != known.leftOut) records.update { it.copy(leftOut = now) }
}

/** As [noteLeftOut] for one of several groups, which leaves the notes of the others. */
internal fun SyncStores.noteShared(
    pkg: String,
    shared: Set<String>,
) {
    if (shared.isNotEmpty()) addLeftOut(pkg, shared.associateWith { LeftOut.SHARED_FOLDER })
}

/** Notes the matched games of [pkg] without an ID whose saves one of [groups] has under the ID. */
internal fun SyncStores.noteWithoutId(
    pkg: String,
    targets: List<GameTarget>,
    groups: List<CoreGroup>,
) {
    val systems = groups.flatMap { it.definition.platforms }
    val unread =
        targets
            .map { it.game }
            .filter { it.identity == null && (it.platform == null || it.platform in systems) }
    if (groups.isNotEmpty() && unread.isNotEmpty()) {
        addLeftOut(pkg, unread.associate { it.path to LeftOut.NO_ID })
    }
}

private fun SyncStores.addLeftOut(
    pkg: String,
    reasons: Map<String, LeftOut>,
) {
    records.update { it.copy(leftOut = it.leftOut + reasons.mapKeys { (path, _) -> GameKey(pkg, path) }) }
}
