package io.github.theprismsystem.savehalla.core.backup

/** Records an earlier version wrote, as this one keeps them. */
fun SyncRecords.upgraded(): SyncRecords = keyedByPackage().withPutBacksApart()

/** Moves the put-backs alpha.2 noted on the game's own record to [SyncRecords.pendingPutBacks]. */
private fun SyncRecords.withPutBacksApart(): SyncRecords {
    val noted = games.mapNotNull { (key, record) -> record.pendingPutBack?.let { key to it } }.toMap()
    if (noted.isEmpty()) return this
    return copy(
        pendingPutBacks = noted + pendingPutBacks,
        games = games.mapValues { (_, record) -> record.copy(pendingPutBack = null) },
    )
}

/**
 * Moves records kept by game path, as alpha.1 kept them, to their package's key. A record whose
 * package can't be told is dropped, so that game is synced once more.
 */
private fun SyncRecords.keyedByPackage(): SyncRecords {
    if ((games.keys + conflicts.keys).none(::isPathKey)) return this
    return copy(
        games =
            games.entries
                .mapNotNull { (key, record) ->
                    if (!isPathKey(key)) key to record else record.pkg?.let { recordKey(it, key) to record }
                }.toMap(),
        conflicts = conflicts.mapKeys { (key, conflict) -> if (isPathKey(key)) conflict.key else key },
    )
}

/** Game paths are absolute; package-keyed entries start with the package. */
private fun isPathKey(key: String) = key.startsWith("/")
