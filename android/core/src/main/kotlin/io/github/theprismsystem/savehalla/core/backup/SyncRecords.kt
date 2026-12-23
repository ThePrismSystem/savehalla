package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import kotlinx.serialization.Serializable

/** What was last backed up, per local game path, and sigil's state per `<platform>/<layout>` in base64. */
@Serializable
data class SyncRecords(
    val games: Map<String, GameRecord> = emptyMap(),
    val sigilState: Map<String, String> = emptyMap(),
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
)

/** Changes the game's record; a game now matched to another ROM starts a fresh one. */
internal fun SyncRecords.withGame(
    path: String,
    romId: Int,
    change: (GameRecord) -> GameRecord,
): SyncRecords {
    val current = games[path]?.takeIf { it.romId == romId } ?: GameRecord(romId)
    return copy(games = games + (path to change(current)))
}
