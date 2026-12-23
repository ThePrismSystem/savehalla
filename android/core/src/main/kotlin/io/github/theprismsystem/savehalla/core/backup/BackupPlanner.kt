package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.matches
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.LocalGame

/** A local game matched to a RomM ROM; [contentPath] is the path sigil names its saves after. */
data class GameTarget(
    val game: LocalGame,
    val romId: Int,
    val contentPath: String,
)

/** A save state to upload; [path] is relative to the save root. */
data class StateTarget(
    val target: GameTarget,
    val slot: Int,
    val path: String,
    val sha256: String,
    val entry: FileEntry,
)

/** [entries] holds, per game path, the save files found for it, recorded once its unit is backed up. */
data class BackupPlan(
    val collect: List<GameTarget>,
    val states: List<StateTarget>,
    val entries: Map<String, Map<String, FileEntry>> = emptyMap(),
)

/** Picks the games and states that changed since the last backup. [stateHash] gives a state file's SHA-256. */
class BackupPlanner(
    private val stateHash: suspend (String) -> String,
) {
    suspend fun plan(
        definition: EmulatorDefinition,
        targets: List<GameTarget>,
        located: Map<String, List<String>>,
        now: SaveSnapshot,
        records: SyncRecords,
    ): BackupPlan {
        val entries =
            targets.associate { target ->
                target.game.path to
                    located[target.game.path]
                        .orEmpty()
                        .mapNotNull { path ->
                            now.entries[path]?.let { path to it }
                        }.toMap()
            }
        val current =
            targets.associate {
                it.game.path to
                    records.games[it.game.path]?.takeIf { record -> record.romId == it.romId }
            }
        val collect = targets.filter { needsCollect(entries.getValue(it.game.path), current[it.game.path]) }
        val states = targets.flatMap { statesOf(definition, it, now, current[it.game.path]) }
        return BackupPlan(collect, states, entries)
    }

    private fun needsCollect(
        entries: Map<String, FileEntry>,
        record: GameRecord?,
    ): Boolean =
        entries.isNotEmpty() &&
            (record == null || entries.any { (path, entry) -> SaveSnapshot.differs(entry, record.snapshot[path]) })

    private suspend fun statesOf(
        definition: EmulatorDefinition,
        target: GameTarget,
        now: SaveSnapshot,
        record: GameRecord?,
    ): List<StateTarget> {
        val identity = target.game.identity ?: return emptyList()
        return definition.states.flatMap { rule ->
            now.entries
                .filter { (path, entry) -> !entry.isDirectory && path.substringBeforeLast('/', "") == rule.folder }
                .mapNotNull { (path, entry) ->
                    rule.matches(path.substringAfterLast('/'), identity)?.let { slot ->
                        stateTarget(target, slot, path, entry, record)
                    }
                }
        }
    }

    /** A state file not touched since its last upload isn't read again. */
    private suspend fun stateTarget(
        target: GameTarget,
        slot: Int,
        path: String,
        entry: FileEntry,
        record: GameRecord?,
    ): StateTarget? {
        val untouched =
            record != null && slot in record.stateHashes && !SaveSnapshot.differs(entry, record.snapshot[path])
        val sha = if (untouched) null else stateHash(path)
        return if (sha == null ||
            record?.stateHashes?.get(slot) == sha
        ) {
            null
        } else {
            StateTarget(target, slot, path, sha, entry)
        }
    }
}
