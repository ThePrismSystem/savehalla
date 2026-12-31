package io.github.theprismsystem.savehalla.core.backup

/** Records an earlier version wrote, as this one keeps them. */
fun SyncRecords.upgraded(): SyncRecords =
    keyedByPackage()
        .withPutBacksApart()
        .withErrorsBySource()
        .withPulledIdsApart()
        .withoutSharedVolumeErrors()

/** How alpha.1 kept a save pulled without RomM's hash in the hash's place: this text, then RomM's ID for it. */
private const val ALPHA_ONE_ID = "\u0000RomM save "

/** Moves those IDs to [GameRecord.pulledSaveId]. */
private fun SyncRecords.withPulledIdsApart(): SyncRecords =
    copy(
        games =
            games.mapValues { (_, record) ->
                val id = record.contentHash?.takeIf { it.startsWith(ALPHA_ONE_ID) }?.removePrefix(ALPHA_ONE_ID)
                if (id == null) record else record.copy(contentHash = null, pulledSaveId = id.toIntOrNull())
            },
    )

/** Drops the errors that versions before alpha.12 noted for volumes that all games share, to look at them again. */
private fun SyncRecords.withoutSharedVolumeErrors(): SyncRecords =
    copy(
        games =
            games.mapValues { (_, record) ->
                val files = record.snapshot.keys
                val shared = files.isNotEmpty() && files.all(SaveLocator::isSharedVolume)
                val error = record.errors.save.orEmpty()
                if (error.startsWith(UNOWNED) || (shared && error.startsWith(NOT_COLLECTED))) {
                    record.copy(snapshot = emptyMap(), errors = record.errors.copy(save = null))
                } else {
                    record
                }
            },
    )

/** Moves the put-backs alpha.2 noted on the game's own record to [SyncRecords.pendingPutBacks]. */
private fun SyncRecords.withPutBacksApart(): SyncRecords {
    val noted = games.mapNotNull { (key, record) -> record.pendingPutBack?.let { key to it } }.toMap()
    if (noted.isEmpty()) return this
    return copy(
        pendingPutBacks = noted + pendingPutBacks,
        games = games.mapValues { (_, record) -> record.copy(pendingPutBack = null) },
    )
}

/** Moves the one error alpha.2 kept per game to the save's, which it most often was about. */
private fun SyncRecords.withErrorsBySource(): SyncRecords =
    if (games.values.none { it.lastError != null }) {
        this
    } else {
        copy(
            games =
                games.mapValues { (_, record) ->
                    record.lastError?.let { record.copy(lastError = null, errors = record.errors.copy(save = it)) }
                        ?: record
                },
        )
    }

/**
 * Moves records kept by game path, as alpha.1 kept them, to their package's key. A record whose
 * package can't be told is dropped, so that game is synced once more. So is a conflict over a state
 * that names only its slot, as alpha.2's do: the next sync finds it again.
 */
private fun SyncRecords.keyedByPackage(): SyncRecords =
    copy(
        games =
            games.entries
                .mapNotNull { (key, record) ->
                    if (key.pkg.isEmpty()) record.pkg?.let { key.copy(pkg = it) to record } else key to record
                }.toMap(),
        conflicts = conflicts.values.filter { it.slot == null || it.statePath != null }.associateBy { it.key },
        noCore = noCore.filter { it.pkg.isNotEmpty() }.toSet(),
    )

/** The slots of the states synced, in order, those alpha.2 recorded included. */
fun GameRecord.stateSlots(): List<Int> = (states.values.map { it.slot } + stateHashes.keys).distinct().sorted()

/**
 * This record with the states alpha.2 kept by slot under the files they're about, as [slotOf] reads
 * their names. One whose file the record doesn't have is dropped, and that state is compared anew.
 */
fun GameRecord.withStatesByFile(slotOf: (path: String) -> Int?): GameRecord {
    if (stateHashes.isEmpty()) return this
    val files = snapshot.keys.mapNotNull { path -> slotOf(path)?.let { it to path } }.toMap()
    val moved =
        stateHashes.entries
            .mapNotNull { (slot, sha) ->
                files[slot]?.let { it to StateRecord(slot, sha, stateRemoteHashes[slot]) }
            }.toMap()
    return copy(states = moved + states, stateHashes = emptyMap(), stateRemoteHashes = emptyMap())
}
