package io.github.theprismsystem.savehalla.core.backup

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.StateRule
import io.github.theprismsystem.savehalla.core.definitions.matches
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.romm.title
import java.io.IOException

/**
 * A local game matched to a RomM ROM. [contentPath] is the path sigil names its saves after. For a
 * set of discs, [game] is the first and [otherDiscs] the rest.
 */
data class GameTarget(
    val game: LocalGame,
    val romId: Int,
    val contentPath: String,
    val matchedBy: MatchedBy = MatchedBy.HASH,
    val otherDiscs: List<LocalGame> = emptyList(),
) {
    /** Every local file of the game. */
    val paths: List<String> get() = listOf(game.path) + otherDiscs.map { it.path }

    /** Each disc's ID, since a save can carry any of them. Empty for a game of one file. */
    val discIds: List<String>
        get() =
            if (otherDiscs.isEmpty()) {
                emptyList()
            } else {
                (listOf(game) + otherDiscs).mapNotNull { it.identity?.titleId }.filter { it.isNotBlank() }.distinct()
            }
}

/** A save state to upload. [path] is relative to the save root. */
data class StateTarget(
    val target: GameTarget,
    val slot: Int,
    val path: String,
    val sha256: String,
    val entry: FileEntry,
)

/** A state file of [target]'s, at [path] below the save root, that couldn't be read. */
data class UnreadableState(
    val target: GameTarget,
    val path: String,
)

/**
 * [entries] holds, per game path, the save files found for it, recorded once its unit is backed up.
 * [stateFiles] is the slot of every state file found for it, changed or not, without empty ones. [force] are the
 * games, by path, to upload even when sigil finds them unchanged. [otherProfile] are those whose save is of
 * another profile than the one last synced.
 *
 * Two-way sync adds these, by game path:
 * - [overwrite]: those that replace RomM's newer save
 * - [madeFrom]: RomM's save that each one to upload was made from, where that is known
 * - [inRomm]: those RomM has a save for. After a restore that came undone, that save can come down
 *   again.
 */
data class BackupPlan(
    val collect: List<GameTarget>,
    val states: List<StateTarget>,
    val entries: Map<String, Map<String, FileEntry>> = emptyMap(),
    val stateFiles: Map<String, Map<String, Int>> = emptyMap(),
    val force: Set<String> = emptySet(),
    val overwrite: Set<String> = emptySet(),
    val inRomm: Set<String> = emptySet(),
    /** State files that couldn't be read. */
    val unreadable: List<UnreadableState> = emptyList(),
    val otherProfile: Set<String> = emptySet(),
    val madeFrom: Map<String, SyncedRow> = emptyMap(),
) {
    /**
     * This plan with the saves collected again that [records] have from another profile than
     * [profile]. Their files can all look unchanged, since each profile's are found by the game's ID.
     */
    fun forProfile(
        profile: String,
        targets: List<GameTarget>,
        records: Map<String, GameRecord>,
    ): BackupPlan {
        val other =
            targets.filter { target ->
                val last = records[target.game.path].forRom(target.romId)?.profile
                last != null && last != profile && !entries[target.game.path].isNullOrEmpty()
            }
        return copy(collect = (collect + other).distinct(), otherProfile = other.map { it.game.path }.toSet())
    }

    /** This plan with the saves of [lost] uploaded again, changed or not. */
    fun sending(lost: List<GameTarget>): BackupPlan =
        copy(collect = (collect + lost).distinct(), force = force + lost.map { it.game.path })

    /** This plan without the games at [paths]. */
    fun without(paths: Set<String>): BackupPlan =
        copy(
            collect = collect.filter { it.game.path !in paths },
            states = states.filter { it.target.game.path !in paths },
            entries = entries - paths,
            stateFiles = stateFiles - paths,
            force = force - paths,
            unreadable = unreadable.filter { it.target.game.path !in paths },
        )
}

/** Chooses the games and states that changed since the last backup. [stateHash] gives a state file's SHA-256. */
class BackupPlanner(
    private val stateHash: suspend (String) -> String,
) {
    suspend fun plan(
        definition: EmulatorDefinition,
        targets: List<GameTarget>,
        located: Map<String, List<String>>,
        now: SaveSnapshot,
        records: Map<String, GameRecord>,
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
                    records[it.game.path].forRom(it.romId)
            }
        val collect = targets.filter { needsCollect(entries.getValue(it.game.path), current[it.game.path]) }
        val stateFiles = targets.associate { it.game.path to stateFilesOf(definition, it, now) }
        val unreadable = mutableListOf<UnreadableState>()
        val states =
            targets.flatMap { target ->
                stateFiles.getValue(target.game.path).mapNotNull { (path, slot) ->
                    try {
                        stateTarget(target, slot, path, now.entries.getValue(path), current[target.game.path])
                    } catch (e: HelperUnavailable) {
                        throw e
                    } catch (_: IOException) {
                        unreadable += UnreadableState(target, path)
                        null
                    }
                }
            }
        // Sigil keeps its state per platform, so a save it already sent for another ROM looks unchanged. So
        // does that of a game file with a new name or folder, which has no record yet.
        val unsent =
            collect
                .filter { records[it.game.path].forRom(it.romId)?.base == null }
                .map { it.game.path }
                .toSet()
        return BackupPlan(collect, states, entries, stateFiles, force = unsent, unreadable = unreadable)
    }

    private fun needsCollect(
        entries: Map<String, FileEntry>,
        record: GameRecord?,
    ): Boolean =
        entries.isNotEmpty() &&
            (
                record == null ||
                    record.putBackHere ||
                    entries.any { (path, entry) -> SaveSnapshot.differs(entry, record.snapshot[path]) }
            )

    /** The game's state files in the snapshot, with their slots. An empty one is no state. */
    private fun stateFilesOf(
        definition: EmulatorDefinition,
        target: GameTarget,
        now: SaveSnapshot,
    ): Map<String, Int> =
        now.entries
            .filter { (_, entry) -> !entry.isDirectory && entry.size > 0 }
            .mapNotNull { (path, _) ->
                definition
                    .stateSlotAt(path, target)
                    ?.let { (_, slot) -> path to slot }
            }.toMap()

    /** A state file not touched since its last upload isn't read again. */
    private suspend fun stateTarget(
        target: GameTarget,
        slot: Int,
        path: String,
        entry: FileEntry,
        record: GameRecord?,
    ): StateTarget? {
        val known = record?.states?.get(path)
        val untouched = known != null && !SaveSnapshot.differs(entry, record.snapshot[path])
        val sha = if (untouched) null else stateHash(path)
        return if (sha == null || known?.sha256 == sha) null else StateTarget(target, slot, path, sha, entry)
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
 * [folder] narrows it to that folder's rule, for a file found on the device. A state in RomM has
 * only its name.
 */
fun EmulatorDefinition.stateSlot(
    fileName: String,
    target: GameTarget,
    folder: String? = null,
): Pair<StateRule, Int>? {
    // A state is named after the disc that was in.
    val names =
        listOf(target.game.identity to stemOf(target.contentPath)) +
            (if (target.otherDiscs.isEmpty()) emptyList() else listOf(target.game) + target.otherDiscs)
                .map { (it.identity ?: target.game.identity) to stemOf(it.path) }
    return states
        .filter { folder == null || it.folder == folder }
        .firstNotNullOfOrNull { rule ->
            names.firstNotNullOfOrNull { (identity, stem) ->
                identity?.let { rule.matches(fileName, it, stem) }?.let { rule to it }
            }
        }
}

/** As [stateSlot], for the file at [path] below the save root. */
fun EmulatorDefinition.stateSlotAt(
    path: String,
    target: GameTarget,
): Pair<StateRule, Int>? = stateSlot(path.substringAfterLast('/'), target, folder = path.substringBeforeLast('/', ""))
