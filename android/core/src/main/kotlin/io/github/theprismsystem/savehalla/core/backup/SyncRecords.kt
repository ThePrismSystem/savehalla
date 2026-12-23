package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import kotlinx.serialization.Serializable

/** What was last backed up, per local game path, and sigil's state per `<platform>/<layout>` in base64. */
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
    val answers: Map<String, Choice> = emptyMap(),
    /** Packages whose own sync sends saves and states to this RomM server, so SaveHalla leaves them alone. */
    val ownSync: Set<String> = emptySet(),
    /** Games a per-core emulator has no core for yet, by path. */
    val noCore: Set<String> = emptySet(),
)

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
)

/** Changes the game's record as [pkg] backs it up; a game now matched to another ROM starts a fresh one. */
internal fun SyncRecords.withGame(
    path: String,
    romId: Int,
    pkg: String,
    change: (GameRecord) -> GameRecord,
): SyncRecords {
    val current = games[path]?.takeIf { it.romId == romId } ?: GameRecord(romId)
    return copy(games = games + (path to change(current).copy(pkg = pkg)))
}
