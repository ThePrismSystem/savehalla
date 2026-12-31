package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.question

/**
 * One game on the status screen, as the emulator package [pkg] plays it. [candidates] is how many
 * RomM games match a WHICH_GAME row. [slot] is the state slot of a CONFLICT row over a save state.
 */
data class StatusRow(
    val path: String,
    val pkg: String?,
    val title: String,
    val emulator: String,
    val kind: RowKind,
    val atMs: Long?,
    val retryAtMs: Long?,
    val candidates: Int = 0,
    val slot: Int? = null,
    /** The conflict a CONFLICT row asks about. */
    val conflict: ConflictKey? = null,
    /** Why the last sync of a FAILED row failed. */
    val problem: String? = null,
) {
    /**
     * Tells the row from any other in a list. One game file can have a row for each emulator that
     * plays it. It can also have one for each save and state of it that changed on both sides.
     */
    val key: String get() = conflict?.toString() ?: pkg?.let { GameKey(it, path).toString() } ?: path
}

enum class RowKind {
    UPLOADED,
    DOWNLOADED,
    UPLOADING,
    WAITING,
    FAILED,
    NOT_IN_ROMM,
    WHICH_GAME,
    CONFLICT,

    /** Its emulator's sync hasn't run since the emulator closed, so what changed isn't known yet. */
    QUEUED,
    ;

    /** The row asks the player something: which game it is, or which save to keep. */
    val asks: Boolean get() = this == WHICH_GAME || this == CONFLICT
}

/**
 * What the records don't hold:
 * - games uploading now
 * - uploads waiting for RomM with their next try
 * - the emulator packages whose sync is [queued]
 * - when the next periodic check runs
 */
data class SyncActivity(
    val uploading: Set<GameKey> = emptySet(),
    val waiting: Map<GameKey, Long> = emptyMap(),
    val nextCheckMs: Long? = null,
    val queued: Set<String> = emptySet(),
)

/** The status screen's two lists: games that need an answer, then failed games and the most recent backups. */
object StatusRows {
    const val RECENT = 20

    /** [asking] gives the package whose run found each game of WHICH_GAME. [nameOf] names a package's emulator. */
    fun from(
        records: SyncRecords,
        matches: Map<String, MatchResult>,
        activity: SyncActivity,
        asking: Map<String, String>,
        nameOf: (String) -> String,
    ): Pair<List<StatusRow>, List<StatusRow>> {
        val needs = needingAnswers(records, matches, asking, nameOf)
        // Which RomM game a file is concerns every emulator that plays it. A conflict concerns only
        // its own.
        val unmatched = needs.filter { it.kind == RowKind.WHICH_GAME }.map { it.path }.toSet()
        val conflicting = needs.mapNotNull { it.conflict?.game }.toSet()
        val answered = { key: GameKey -> key.path in unmatched || key in conflicting }
        val known =
            records.games
                // Nothing syncs a game with a shared folder, so its row would call an old copy current.
                .filterKeys { !answered(it) && records.leftOut[it] != LeftOut.SHARED_FOLDER }
                .map { (key, record) -> recent(key, record, matches[key.path], activity, nameOf(key.pkg)) }
        val starting =
            activity.uploading.filter { it !in records.games && !answered(it) }.map {
                StatusRow(
                    path = it.path,
                    pkg = it.pkg,
                    title = stemOf(it.path),
                    emulator = nameOf(it.pkg),
                    kind = RowKind.UPLOADING,
                    atMs = null,
                    retryAtMs = null,
                )
            }
        val recent =
            (known + starting).sortedWith(
                compareBy<StatusRow> { it.kind != RowKind.UPLOADING }.thenByDescending { it.atMs ?: Long.MIN_VALUE },
            )
        // A failed game stays listed however old it is. The rest fill the list up to RECENT.
        val failed = recent.count { it.kind == RowKind.FAILED }
        val newest = recent.filter { it.kind != RowKind.FAILED }.take((RECENT - failed).coerceAtLeast(0)).toSet()
        return needs to recent.filter { it.kind == RowKind.FAILED || it in newest }
    }

    /** Games whose files could be several of RomM's, and saves or states that changed on both sides. */
    private fun needingAnswers(
        records: SyncRecords,
        matches: Map<String, MatchResult>,
        asking: Map<String, String>,
        nameOf: (String) -> String,
    ): List<StatusRow> {
        val which =
            matches.mapNotNull { (path, match) ->
                (match as? MatchResult.Several)?.let {
                    StatusRow(
                        path = path,
                        pkg = asking[path],
                        title = stemOf(path),
                        emulator = asking[path]?.let(nameOf).orEmpty(),
                        kind = RowKind.WHICH_GAME,
                        atMs = null,
                        retryAtMs = null,
                        candidates = it.candidates.size,
                    )
                }
            }
        val conflicts =
            records.conflicts.values.map {
                StatusRow(
                    path = it.path,
                    pkg = it.pkg,
                    title = title(it.path, matches[it.path]),
                    emulator = nameOf(it.pkg),
                    kind = RowKind.CONFLICT,
                    atMs = null,
                    retryAtMs = null,
                    slot = it.slot,
                    conflict = it.key,
                )
            }
        return (which + conflicts).sortedWith(compareBy<StatusRow> { it.title.lowercase() }.thenBy { it.slot ?: -1 })
    }

    /**
     * Matches for the status screen. A recorded game is its RomM game, or not in RomM once RomM has
     * dropped it. A game waiting for an answer is matched again without hashing.
     */
    fun matches(
        records: SyncRecords,
        waitingAnswer: List<LocalGame>,
        catalog: RommCatalog,
        answers: MatchAnswers,
    ): Map<String, MatchResult> {
        val recorded =
            records.games.entries.associate { (key, record) ->
                key.path to
                    (catalog.byId(record.romId)?.let { MatchResult.Matched(it, MatchedBy.ID) } ?: MatchResult.NotInRomm)
            }
        val matcher = Matcher { it }
        return recorded +
            waitingAnswer.associate { game ->
                game.path to matcher.match(game, catalog, answers).let { it.question() ?: it }
            }
    }

    private fun recent(
        key: GameKey,
        record: GameRecord,
        match: MatchResult?,
        activity: SyncActivity,
        emulator: String,
    ): StatusRow {
        val retry = activity.waiting[key]
        val pulled = record.pulledAtMs?.takeIf { it > (record.uploadedAtMs ?: Long.MIN_VALUE) }
        val kind =
            when {
                key in activity.uploading -> RowKind.UPLOADING
                retry != null -> RowKind.WAITING
                record.problem != null -> RowKind.FAILED
                match == MatchResult.NotInRomm -> RowKind.NOT_IN_ROMM
                key.pkg in activity.queued -> RowKind.QUEUED
                pulled != null -> RowKind.DOWNLOADED
                else -> RowKind.UPLOADED
            }
        val retryAt = if (kind == RowKind.FAILED) activity.nextCheckMs else retry
        return StatusRow(
            path = key.path,
            pkg = key.pkg,
            title = title(key.path, match),
            emulator = emulator,
            kind = kind,
            atMs = pulled ?: record.uploadedAtMs,
            retryAtMs = retryAt,
            problem = record.problem.takeIf { kind == RowKind.FAILED },
        )
    }

    private fun title(
        path: String,
        match: MatchResult?,
    ) = gameTitle((match as? MatchResult.Matched)?.rom, path)
}
