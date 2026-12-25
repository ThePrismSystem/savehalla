package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.backup.pathOfKey
import io.github.theprismsystem.savehalla.core.backup.recordKey
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.question

/**
 * One game on the status screen. [candidates] is how many RomM games match a WHICH_GAME row; [slot]
 * is the state slot of a CONFLICT row over a save state.
 */
data class StatusRow(
    val path: String,
    val title: String,
    val emulator: String,
    val kind: RowKind,
    val atMs: Long?,
    val retryAtMs: Long?,
    val candidates: Int = 0,
    val slot: Int? = null,
    val id: String? = null,
) {
    /**
     * What the row stands for: its conflict in [SyncRecords.conflicts] for a CONFLICT row, its record
     * in [SyncRecords.games] for a game SaveHalla has synced, otherwise the game's path. Unique in a
     * list, since one game file can have a record for each emulator that plays it.
     */
    val key: String get() = id ?: path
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
    ;

    /** The row asks the player something: which game it is, or which save to keep. */
    val asks: Boolean get() = this == WHICH_GAME || this == CONFLICT
}

/**
 * What the records don't hold: games uploading now, uploads waiting for RomM with their next try,
 * and when the next periodic check runs.
 */
data class SyncActivity(
    val uploading: Set<String> = emptySet(),
    val waiting: Map<String, Long> = emptyMap(),
    val nextCheckMs: Long? = null,
)

/** The status screen's two lists: games that need an answer, then failed games and the most recent backups. */
object StatusRows {
    const val RECENT = 20

    /** [emulators] gives the emulator name for a record key ([recordKey]) or a game path, where known. */
    fun from(
        records: SyncRecords,
        matches: Map<String, MatchResult>,
        activity: SyncActivity,
        emulators: Map<String, String>,
    ): Pair<List<StatusRow>, List<StatusRow>> {
        val needs = needingAnswers(records, matches, emulators)
        val answered = needs.map { it.path }.toSet()
        val known =
            records.games
                .filterKeys { pathOfKey(it) !in answered }
                .map { (key, record) ->
                    val path = pathOfKey(key)
                    recent(path, record, matches[path], activity, (emulators[key] ?: emulators[path]).orEmpty())
                        .copy(id = key)
                }
        val starting =
            (
                activity.uploading -
                    records.games.keys
                        .map(::pathOfKey)
                        .toSet() - answered
            ).map { path ->
                StatusRow(
                    path = path,
                    title = stemOf(path),
                    emulator = emulators[path].orEmpty(),
                    kind = RowKind.UPLOADING,
                    atMs = null,
                    retryAtMs = null,
                )
            }
        val recent =
            (known + starting).sortedWith(
                compareBy<StatusRow> { it.kind != RowKind.UPLOADING }.thenByDescending { it.atMs ?: Long.MIN_VALUE },
            )
        // A failed game stays listed however old it is; the rest fill the list up to RECENT.
        val failed = recent.count { it.kind == RowKind.FAILED }
        val newest = recent.filter { it.kind != RowKind.FAILED }.take((RECENT - failed).coerceAtLeast(0)).toSet()
        return needs to recent.filter { it.kind == RowKind.FAILED || it in newest }
    }

    /** Games whose files could be several of RomM's, and saves or states that changed on both sides. */
    private fun needingAnswers(
        records: SyncRecords,
        matches: Map<String, MatchResult>,
        emulators: Map<String, String>,
    ): List<StatusRow> {
        val which =
            matches.mapNotNull { (path, match) ->
                (match as? MatchResult.Several)?.let {
                    StatusRow(
                        path = path,
                        title = stemOf(path),
                        emulator = emulators[path].orEmpty(),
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
                    title = title(it.path, matches[it.path]),
                    emulator = emulators[it.path].orEmpty(),
                    kind = RowKind.CONFLICT,
                    atMs = null,
                    retryAtMs = null,
                    slot = it.slot,
                    id = it.key,
                )
            }
        return (which + conflicts).sortedWith(compareBy<StatusRow> { it.title.lowercase() }.thenBy { it.slot ?: -1 })
    }

    /**
     * Matches for the status screen: a recorded game is its RomM game, or not in RomM once RomM has
     * dropped it; a game waiting for an answer is matched again without hashing.
     */
    fun matches(
        records: SyncRecords,
        waitingAnswer: List<LocalGame>,
        catalog: RommCatalog,
        answers: MatchAnswers,
    ): Map<String, MatchResult> {
        val recorded =
            records.games.entries.associate { (key, record) ->
                pathOfKey(key) to
                    (catalog.byId(record.romId)?.let { MatchResult.Matched(it, MatchedBy.ID) } ?: MatchResult.NotInRomm)
            }
        val matcher = Matcher { it }
        return recorded +
            waitingAnswer.associate { game ->
                game.path to matcher.match(game, catalog, answers).let { it.question() ?: it }
            }
    }

    private fun recent(
        path: String,
        record: GameRecord,
        match: MatchResult?,
        activity: SyncActivity,
        emulator: String,
    ): StatusRow {
        val retry = activity.waiting[path]
        val pulled = record.pulledAtMs?.takeIf { it > (record.uploadedAtMs ?: Long.MIN_VALUE) }
        val kind =
            when {
                path in activity.uploading -> RowKind.UPLOADING
                retry != null -> RowKind.WAITING
                record.lastError != null -> RowKind.FAILED
                match == MatchResult.NotInRomm -> RowKind.NOT_IN_ROMM
                pulled != null -> RowKind.DOWNLOADED
                else -> RowKind.UPLOADED
            }
        val retryAt = if (kind == RowKind.FAILED) activity.nextCheckMs else retry
        return StatusRow(
            path = path,
            title = title(path, match),
            emulator = emulator,
            kind = kind,
            atMs = pulled ?: record.uploadedAtMs,
            retryAtMs = retryAt,
        )
    }

    private fun title(
        path: String,
        match: MatchResult?,
    ) = gameTitle((match as? MatchResult.Matched)?.rom, path)
}
