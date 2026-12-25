package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.definitions.matches
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.title
import java.io.IOException

/** A local game matched to a RomM ROM; [contentPath] is the path sigil names its saves after. */
data class GameTarget(
    val game: LocalGame,
    val romId: Int,
    val contentPath: String,
    val matchedBy: MatchedBy = MatchedBy.HASH,
)

/** A save state to upload; [path] is relative to the save root. */
data class StateTarget(
    val target: GameTarget,
    val slot: Int,
    val path: String,
    val sha256: String,
    val entry: FileEntry,
)

/**
 * [entries] holds, per game path, the save files found for it, recorded once its unit is backed up;
 * [stateFiles], every state file found for it by slot, changed or not. Two-way sync adds the games
 * to upload even when sigil finds them unchanged ([force]) and those that replace RomM's newer save
 * ([overwrite]), by game path.
 */
data class BackupPlan(
    val collect: List<GameTarget>,
    val states: List<StateTarget>,
    val entries: Map<String, Map<String, FileEntry>> = emptyMap(),
    val stateFiles: Map<String, Map<Int, String>> = emptyMap(),
    val force: Set<String> = emptySet(),
    val overwrite: Set<String> = emptySet(),
    /** Games with a state file that couldn't be read, with what to note on the game. */
    val unreadable: Map<GameTarget, String> = emptyMap(),
) {
    /** This plan without the games at [paths]. */
    fun without(paths: Set<String>): BackupPlan =
        copy(
            collect = collect.filter { it.game.path !in paths },
            states = states.filter { it.target.game.path !in paths },
            entries = entries - paths,
            stateFiles = stateFiles - paths,
            force = force - paths,
            unreadable = unreadable.filterKeys { it.game.path !in paths },
        )
}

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
                    records.games[it.game.path].forRom(it.romId)
            }
        val collect = targets.filter { needsCollect(entries.getValue(it.game.path), current[it.game.path]) }
        val stateFiles = targets.associate { it.game.path to stateFilesOf(definition, it, now) }
        val unreadable = mutableMapOf<GameTarget, String>()
        val states =
            targets.flatMap { target ->
                stateFiles.getValue(target.game.path).mapNotNull { (slot, path) ->
                    try {
                        stateTarget(target, slot, path, now.entries.getValue(path), current[target.game.path])
                    } catch (e: HelperGone) {
                        throw e
                    } catch (_: IOException) {
                        unreadable[target] = UNREADABLE + path.substringAfterLast('/')
                        null
                    }
                }
            }
        // Sigil keeps its state per platform, so a save it already sent for another ROM looks unchanged.
        val rematched =
            collect
                .filter { records.games[it.game.path]?.let { record -> record.romId != it.romId } == true }
                .map { it.game.path }
                .toSet()
        return BackupPlan(collect, states, entries, stateFiles, force = rematched, unreadable = unreadable)
    }

    private fun needsCollect(
        entries: Map<String, FileEntry>,
        record: GameRecord?,
    ): Boolean =
        entries.isNotEmpty() &&
            (record == null || entries.any { (path, entry) -> SaveSnapshot.differs(entry, record.snapshot[path]) })

    /** The game's state files in the snapshot, by slot. */
    private fun stateFilesOf(
        definition: EmulatorDefinition,
        target: GameTarget,
        now: SaveSnapshot,
    ): Map<Int, String> =
        now.entries
            .filter { (_, entry) -> !entry.isDirectory }
            .mapNotNull { (path, _) ->
                definition
                    .stateSlot(path.substringAfterLast('/'), target, folder = path.substringBeforeLast('/', ""))
                    ?.let { (_, slot) -> slot to path }
            }.toMap()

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

/** The save files found for the game at [path], in the order they were found. */
fun BackupPlan.located(path: String): List<String> = entries[path].orEmpty().keys.toList()

/** A game file's name without its folder or extension. */
fun stemOf(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')

/** The name SaveHalla shows for the game at [path]: [rom]'s title when it matched one, else the file's stem. */
fun gameTitle(
    rom: CatalogRom?,
    path: String,
): String = rom?.title ?: stemOf(path)

/**
 * The rule and slot [fileName] holds among [target]'s states, or null when it isn't one of them.
 * [folder] narrows it to that folder's rule, for a file found on the device; a state in RomM has
 * only its name.
 */
fun EmulatorDefinition.stateSlot(
    fileName: String,
    target: GameTarget,
    folder: String? = null,
): Pair<StateRule, Int>? {
    val identity = target.game.identity ?: return null
    val stem = stemOf(target.contentPath)
    return states
        .filter { folder == null || it.folder == folder }
        .firstNotNullOfOrNull { rule -> rule.matches(fileName, identity, stem)?.let { rule to it } }
}
