package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog

/** One game on the status screen. [candidates] is how many RomM games match a WHICH_GAME row. */
data class StatusRow(
    val path: String,
    val title: String,
    val emulator: String,
    val kind: RowKind,
    val atMs: Long?,
    val retryAtMs: Long?,
    val candidates: Int = 0,
)

enum class RowKind { UPLOADED, UPLOADING, WAITING, FAILED, NOT_IN_ROMM, WHICH_GAME }

/**
 * What the records don't hold: games uploading now, uploads waiting for RomM with their next try,
 * and when the next periodic check runs.
 */
data class SyncActivity(
    val uploading: Set<String> = emptySet(),
    val waiting: Map<String, Long> = emptyMap(),
    val nextCheckMs: Long? = null,
)

/** The status screen's two lists: games that need an answer, then the most recent backups. */
object StatusRows {
    const val RECENT = 20

    /** [emulators] gives the emulator name for a game path, where known. */
    fun from(
        records: SyncRecords,
        matches: Map<String, MatchResult>,
        activity: SyncActivity,
        emulators: Map<String, String>,
    ): Pair<List<StatusRow>, List<StatusRow>> {
        val needs =
            matches
                .mapNotNull { (path, match) ->
                    (match as? MatchResult.Several)?.let {
                        StatusRow(
                            path,
                            stem(path),
                            emulators[path].orEmpty(),
                            RowKind.WHICH_GAME,
                            null,
                            null,
                            it.candidates.size,
                        )
                    }
                }.sortedBy { it.title.lowercase() }
        val answered = needs.map { it.path }.toSet()
        val known =
            records.games
                .filterKeys { it !in answered }
                .map { (path, record) -> recent(path, record, matches[path], activity, emulators[path].orEmpty()) }
        val starting =
            (activity.uploading - records.games.keys - answered).map { path ->
                StatusRow(path, stem(path), emulators[path].orEmpty(), RowKind.UPLOADING, null, null)
            }
        val recent =
            (known + starting).sortedWith(
                compareBy<StatusRow> { it.kind != RowKind.UPLOADING }.thenByDescending { it.atMs ?: Long.MIN_VALUE },
            )
        return needs to recent.take(RECENT)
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
            records.games.mapValues { (_, record) ->
                catalog.byId(record.romId)?.let { MatchResult.Matched(it, MatchedBy.ID) } ?: MatchResult.NotInRomm
            }
        val matcher = Matcher { it }
        return recorded + waitingAnswer.associate { it.path to matcher.match(it, catalog, answers) }
    }

    private fun recent(
        path: String,
        record: GameRecord,
        match: MatchResult?,
        activity: SyncActivity,
        emulator: String,
    ): StatusRow {
        val retry = activity.waiting[path]
        val kind =
            when {
                path in activity.uploading -> RowKind.UPLOADING
                retry != null -> RowKind.WAITING
                record.lastError != null -> RowKind.FAILED
                match == MatchResult.NotInRomm -> RowKind.NOT_IN_ROMM
                else -> RowKind.UPLOADED
            }
        val title = (match as? MatchResult.Matched)?.rom?.let { it.name ?: it.fsName } ?: stem(path)
        val retryAt = if (kind == RowKind.FAILED) activity.nextCheckMs else retry
        return StatusRow(path, title, emulator, kind, record.uploadedAtMs, retryAt)
    }

    private fun stem(path: String) = path.substringAfterLast('/').substringBeforeLast('.')
}
