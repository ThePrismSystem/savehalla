package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.sync.AnswersSerializer
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlinx.serialization.Serializable

/**
 * What was last backed up, per emulator package and local game path ([recordKey]), and sigil's state
 * per `<platform>/<layout>` in base64.
 */
@Serializable
data class SyncRecords(
    val games: Map<String, GameRecord> = emptyMap(),
    val sigilState: Map<String, String> = emptyMap(),
    /** The save root each emulator package's last run found. */
    val saveRoots: Map<String, String> = emptyMap(),
    /** The profiles an emulator package keeps saves for, when sigil asked which one to read. */
    val profileChoices: Map<String, List<String>> = emptyMap(),
    /** Saves and states that changed on both sides, by [Conflict.key]. */
    val conflicts: Map<String, Conflict> = emptyMap(),
    /** The player's answers to conflicts, by [Conflict.key], for the next sync to act on. */
    @Serializable(with = AnswersSerializer::class)
    val answers: Map<String, Choice> = emptyMap(),
    /** Packages whose own sync sends saves and states to this RomM server, so SaveHalla leaves them alone. */
    val ownSync: Set<String> = emptySet(),
    /** Games a per-core emulator has no core for yet, by path. */
    val noCore: Set<String> = emptySet(),
    /** Why each emulator package's last run stopped early; a run that finishes clears it. */
    val emulatorErrors: Map<String, EmulatorError> = emptyMap(),
)

/** What stopped an emulator's last sync run, and when. */
@Serializable
data class EmulatorError(
    val message: String,
    val atMs: Long,
)

/** Notes [error] for [pkg]; true when its message differs from the one noted before, so the player hears of it. */
fun SyncRecords.withEmulatorError(
    pkg: String,
    error: EmulatorError,
): Pair<SyncRecords, Boolean> =
    copy(emulatorErrors = emulatorErrors + (pkg to error)) to (emulatorErrors[pkg]?.message != error.message)

/** [snapshot] holds the save and state files as they were when last backed up or found unchanged. */
@Serializable
data class GameRecord(
    val romId: Int,
    val snapshot: Map<String, FileEntry> = emptyMap(),
    val contentHash: String? = null,
    val uploadedAtMs: Long? = null,
    val stateHashes: Map<Int, String> = emptyMap(),
    val lastError: String? = null,
    /** The emulator package that last backed the game up. */
    val pkg: String? = null,
    /** The version of the emulator that made the save last uploaded. */
    val emulatorVersion: String? = null,
    /** The RomM slot [contentHash] was last synced with. */
    val slot: String? = null,
    /** RomM's own hash of each state slot as it was when last synced. */
    val stateRemoteHashes: Map<Int, String> = emptyMap(),
    /** When a save or state last came down from RomM. */
    val pulledAtMs: Long? = null,
    /**
     * The safety copy of a restore that stopped partway and couldn't be written back then. The next
     * run writes it back first, and the game isn't planned until that works.
     */
    val pendingPutBack: String? = null,
)

/** The key of [pkg]'s record of the game at [path]. A package name has no colon, so the first one ends it. */
fun recordKey(
    pkg: String,
    path: String,
): String = "$pkg:$path"

/** The game path in a record key. */
fun pathOfKey(key: String): String = key.substringAfter(':')

/** The package in a record key. */
fun packageOfKey(key: String): String = key.substringBefore(':')

/** [pkg]'s record of the game at [path]. */
fun SyncRecords.game(
    pkg: String,
    path: String,
): GameRecord? = games[recordKey(pkg, path)]

/** These records with [conflict] waiting for the player, in place of any earlier one for the same save. */
fun SyncRecords.withConflict(conflict: Conflict): SyncRecords = copy(conflicts = conflicts + (conflict.key to conflict))

/** This record, unless it's for another RomM game: a game matched to another one starts over. */
fun GameRecord?.forRom(romId: Int): GameRecord? = this?.takeIf { it.romId == romId }

/** [pkg]'s records keyed by game path, as the planners read them. Only for reading: never write it back. */
fun SyncRecords.forPackage(pkg: String): SyncRecords =
    copy(games = games.filterKeys { packageOfKey(it) == pkg }.mapKeys { pathOfKey(it.key) })

/**
 * Moves records kept by game path, as alpha.1 kept them, to their package's key. A record or answer
 * whose package can't be told is dropped, so that game is synced or asked about once more.
 */
fun SyncRecords.keyedByPackage(): SyncRecords {
    if ((games.keys + conflicts.keys + answers.keys).none(::isPathKey)) return this

    fun pkgOf(key: String) = conflicts[key]?.pkg ?: games[key.substringBefore('#')]?.pkg
    return copy(
        games =
            games.entries
                .mapNotNull { (key, record) ->
                    if (!isPathKey(key)) key to record else record.pkg?.let { recordKey(it, key) to record }
                }.toMap(),
        conflicts = conflicts.mapKeys { (key, conflict) -> if (isPathKey(key)) conflict.key else key },
        answers =
            answers.entries
                .mapNotNull { (key, choice) ->
                    if (!isPathKey(key)) key to choice else pkgOf(key)?.let { "$it:$key" to choice }
                }.toMap(),
    )
}

/** Game paths are absolute; package-keyed entries start with the package. */
private fun isPathKey(key: String) = key.startsWith("/")

/** Changes [pkg]'s record of the game; a game now matched to another ROM starts a fresh one. */
internal fun SyncRecords.withGame(
    path: String,
    romId: Int,
    pkg: String,
    change: (GameRecord) -> GameRecord,
): SyncRecords {
    val key = recordKey(pkg, path)
    val current = games[key].forRom(romId) ?: GameRecord(romId)
    return copy(games = games + (key to change(current).copy(pkg = pkg)))
}
