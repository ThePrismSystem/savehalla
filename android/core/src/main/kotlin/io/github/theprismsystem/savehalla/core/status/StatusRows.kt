package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.CardSave
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.LeftOut
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.backup.idleClaims
import io.github.theprismsystem.savehalla.core.backup.openCoreQuestions
import io.github.theprismsystem.savehalla.core.backup.shownName
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.games.Consoles
import io.github.theprismsystem.savehalla.core.games.GameRow
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.match.MatchResult
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.match.Matcher
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.match.question
import io.github.theprismsystem.savehalla.core.romm.CatalogRom
import io.github.theprismsystem.savehalla.core.share.ShareQuestion
import io.github.theprismsystem.savehalla.core.upload.UploadNote

/**
 * One game on the status screen, as the emulator package [pkg] plays it. [candidates] is how many RomM games match
 * a WHICH_GAME row, or how many cores could play the game while the player has to tell. [slot] is the state slot
 * of a CONFLICT row over a save state.
 */
data class StatusRow(
    val path: String,
    val pkg: String?,
    val title: String,
    val emulator: String,
    val kind: RowKind,
    val atMs: Long? = null,
    val retryAtMs: Long? = null,
    val candidates: Int = 0,
    val slot: Int? = null,
    /** The conflict a CONFLICT row asks about. */
    val conflict: ConflictKey? = null,
    /** Why the last sync of a FAILED row failed, or that of the emulator of a QUEUED one. */
    val problem: String? = null,
    /** What it's a game for, as [io.github.theprismsystem.savehalla.core.games.Consoles] has it. */
    val console: String = "",
    /** Why a game that isn't backed up stays on this device. */
    val reason: NotBackedUp? = null,
    /** How the game was found in RomM. */
    val matchedBy: MatchedBy? = null,
    /** The game's own ID, for one found by it. */
    val titleId: String = "",
    /** While uploads of games are on, why this one or a part of it isn't in RomM yet. */
    val upload: UploadNote? = null,
    /** The emulators of the row play the same save. */
    val sharesSave: Boolean = false,
    /** The saves on a shared card that a WHICH_SAVE row asks about, or that the player gave the game. */
    val cardSaves: List<CardSave> = emptyList(),
    /** The player told which core plays the game, or its system. */
    val coreAnswered: Boolean = false,
    /** Another emulator can use this save. */
    val usable: Boolean = false,
    /** As in [GameRow.notCopied]. */
    val notCopied: Map<String, String> = emptyMap(),
    /** As in [GameRow.parted]. */
    val parted: List<String> = emptyList(),
) {
    /**
     * Tells the row from any other in a list. One game file can have a row for each emulator that
     * plays it. It can also have one for each save and state of it that changed on both sides.
     */
    val key: String get() = conflict?.toString() ?: pkg?.let { GameKey(it, path).toString() } ?: path

    /** Whether this row took the place of the one with [key], as its emulators now have the same save. */
    fun replaces(key: String): Boolean = sharesSave && path == GameKey.parse(key).path
}

/** The system the row is about: that of its game in [library], or of the games that share a card. */
fun StatusRow.consoleIn(
    library: Collection<LocalGame>,
    rom: CatalogRom?,
): String {
    val card =
        cardSaves.firstOrNull()?.platform.takeIf {
            kind == RowKind.WHICH_SAVE || reason == NotBackedUp.CARD_SAVE
        }
    return Consoles.nameOf(library.firstOrNull { if (card == null) it.path == path else it.platform == card }, rom)
}

/**
 * The games with a conflict in an emulator that isn't [watched], which
 * [io.github.theprismsystem.savehalla.core.backup.askingFor] leaves out.
 */
fun SyncRecords.conflictsOutside(watched: Set<String>): Set<GameKey> =
    conflicts.keys
        .map { it.game }
        .filter { it.pkg !in watched }
        .toSet()

enum class RowKind {
    UPLOADED,
    DOWNLOADED,
    UPLOADING,
    WAITING,
    FAILED,
    NOT_IN_ROMM,
    WHICH_GAME,

    /** Nothing tells which RetroArch core plays the game. */
    WHICH_CORE,

    /** Nothing tells which game a save on a shared card is from. */
    WHICH_SAVE,
    CONFLICT,

    /** Emulators that are to have the same save have different ones. */
    WHICH_SAVES,

    /** Its emulator's sync hasn't run since the emulator closed, so what changed isn't known yet. */
    QUEUED,

    /** The game may be in RomM, but its saves can't be backed up. */
    LEFT_OUT,

    /** RomM has a save of the game, and this device has none. */
    ONLY_IN_ROMM,
    ;

    /** The saves stay on this device until the player changes something. */
    val notBackedUp: Boolean get() = this == NOT_IN_ROMM || this == LEFT_OUT

    /** The row asks the player something: which game it is, its core or its save, or which save to keep. */
    val asks: Boolean get() = this in QUESTIONS

    private companion object {
        val QUESTIONS = setOf(WHICH_GAME, WHICH_CORE, WHICH_SAVE, WHICH_SAVES, CONFLICT)
    }
}

/** Why the saves of a game stay on this device. */
enum class NotBackedUp {
    NO_ID,
    HISTORY_UNREADABLE,
    NO_CORE_INFO,
    SHARED_FOLDER,
    NO_CORE_FOLDER,
    NEWER_IN_APP,
    OTHER_FORMAT,
    NO_CARD,
    ARCHIVE,
    SHARED_NAME,
    NO_CORE,
    NOT_IN_ROMM,

    /** Its save and RomM's differ, and its emulator is off, so nothing asks the player which one to keep. */
    EMULATOR_OFF,

    /** A save on a shared card that the player gave no game that syncs. */
    CARD_SAVE,
}

/**
 * What the records don't hold:
 * - games uploading now
 * - uploads waiting for RomM with their next try
 * - the emulator packages whose sync is [queued]
 * - when the next periodic check runs
 * - the games with a conflict that is [unasked], as their emulator is off
 */
data class SyncActivity(
    val uploading: Set<GameKey> = emptySet(),
    val waiting: Map<GameKey, Long> = emptyMap(),
    val nextCheckMs: Long? = null,
    val queued: Set<String> = emptySet(),
    val unasked: Set<GameKey> = emptySet(),
)

/** The status screen's two lists: games that need an answer, then every other game that synced, newest first. */
object StatusRows {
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
        val conflicting = needs.mapNotNull { it.conflict?.game }.toSet() + records.openCoreQuestions.keys
        val answered = { key: GameKey -> key.path in unmatched || key in conflicting }
        val off =
            activity.unasked.filterNot(answered).map {
                StatusRow(
                    path = it.path,
                    pkg = it.pkg,
                    title = title(it.path, matches[it.path]),
                    emulator = nameOf(it.pkg),
                    kind = RowKind.LEFT_OUT,
                    reason = NotBackedUp.EMULATOR_OFF,
                )
            }
        val known =
            records.games
                // Nothing syncs a game with a shared folder, so its row would call an old copy current.
                .filterKeys {
                    !answered(it) && it !in activity.unasked && records.leftOut[it]?.isShared != true
                }.map { (key, record) ->
                    recent(key, record, matches[key.path], activity, nameOf(key.pkg)).copy(
                        cardSaves =
                            records.cardClaims
                                .filter {
                                    it.path == key.path && it.save.pkg == key.pkg
                                }.map { it.save },
                    )
                }
        val starting =
            activity.uploading.filter { it !in records.games && !answered(it) }.map {
                StatusRow(
                    path = it.path,
                    pkg = it.pkg,
                    title = stemOf(it.path),
                    emulator = nameOf(it.pkg),
                    kind = RowKind.UPLOADING,
                )
            }
        val idle =
            records.idleClaims.map {
                whichSave(it, nameOf(it.pkg)).copy(kind = RowKind.LEFT_OUT, reason = NotBackedUp.CARD_SAVE)
            }
        return needs to
            (known + starting + idle + off).sortedWith(
                compareBy<StatusRow> { it.kind != RowKind.UPLOADING }.thenByDescending { it.atMs ?: Long.MIN_VALUE },
            )
    }

    /** The games of [questions], by path, whose emulators have different saves. */
    fun apart(
        questions: Map<String, ShareQuestion>,
        matches: Map<String, MatchResult>,
        nameOf: (String) -> String,
    ): List<StatusRow> =
        questions
            .map { (path, question) ->
                StatusRow(
                    path = path,
                    pkg = null,
                    title = title(path, matches[path]),
                    emulator =
                        question.choices.keys
                            .map(nameOf)
                            .sortedBy { it.lowercase() }
                            .joinToString(" + "),
                    kind = RowKind.WHICH_SAVES,
                    candidates = question.choices.size,
                )
            }.sortedBy { it.title.lowercase() }

    /**
     * Every game with a save but those in [needs], by title: the [synced] ones, and those of [games] that no sync
     * has a record of. Emulators that play the same save share a row, which shows the one that most needs a look.
     */
    fun all(
        synced: List<StatusRow>,
        needs: List<StatusRow>,
        games: List<GameRow>,
    ): List<StatusRow> {
        val unmatched = needs.filter { it.kind in OF_ALL }.map { it.path }.toSet()
        val conflicts = needs.filter { it.kind !in OF_ALL }.map { it.path to it.pkg }.toSet()
        val byPath = synced.groupBy { it.path }
        val used = mutableSetOf<StatusRow>()
        val known =
            games
                .filter { game -> game.path !in unmatched && game.packages.none { game.path to it in conflicts } }
                .flatMap { game ->
                    val saved = byPath[game.path].orEmpty()
                    // The emulators of its saves are turned off now, so the game names none of them.
                    if (game.packages.isEmpty() && saved.isNotEmpty()) {
                        used += saved
                        return@flatMap saved.map { of(game.copy(group = it.emulator), it) }
                    }
                    val own = saved.filter { it.pkg in game.packages }
                    used += own
                    val state =
                        own.minWithOrNull(
                            compareBy<StatusRow> { row ->
                                URGENCY.indexOf(row.kind).takeIf { it >= 0 }
                                    ?: URGENCY.lastIndex
                            }.thenByDescending { it.atMs },
                        )
                    listOf(of(game, state))
                }
        return (known + synced.filter { it !in used && it.path !in unmatched })
            .sortedWith(compareBy<StatusRow> { it.title.lowercase() }.thenBy { it.emulator.lowercase() })
    }

    private fun of(
        game: GameRow,
        synced: StatusRow?,
    ): StatusRow {
        val match = game.match as? MatchResult.Matched
        val first = if (game.onlyInRomm) RowKind.ONLY_IN_ROMM else RowKind.QUEUED
        val row =
            synced ?: StatusRow(
                game.path,
                game.pkg,
                game.title,
                game.group,
                first,
                problem = game.stopped.takeIf { first == RowKind.QUEUED },
            )
        // A game that synced before can be left out since. What happens now, or went wrong, comes first.
        val settled = synced == null || synced.kind in SETTLED
        val reason =
            reasonOf(game)?.takeIf { settled && (synced == null || it != NotBackedUp.NOT_IN_ROMM) }
                ?: row.reason
                ?: NotBackedUp.NOT_IN_ROMM.takeIf { row.kind.notBackedUp }
        return row.copy(
            emulator = game.group,
            kind =
                when {
                    reason == null -> row.kind
                    reason == NotBackedUp.NOT_IN_ROMM -> RowKind.NOT_IN_ROMM
                    else -> RowKind.LEFT_OUT
                },
            console = game.console,
            reason = reason,
            matchedBy = match?.by,
            titleId = match?.rom?.titleId ?: game.titleId,
            upload = game.upload,
            sharesSave = game.sharesSave,
            usable = game.usable && reason == null,
            notCopied = game.notCopied,
            parted = game.parted,
            candidates = if (row.kind == RowKind.ONLY_IN_ROMM) game.cores else row.candidates,
        )
    }

    private fun reasonOf(game: GameRow): NotBackedUp? =
        when {
            game.leftOut != null -> game.leftOut.reason
            game.noCore -> NotBackedUp.NO_CORE
            game.match == MatchResult.NotInRomm -> NotBackedUp.NOT_IN_ROMM
            else -> null
        }

    /** Questions about a game in all its emulators. */
    private val OF_ALL = setOf(RowKind.WHICH_GAME, RowKind.WHICH_SAVES)

    private val SETTLED = setOf(RowKind.UPLOADED, RowKind.DOWNLOADED, RowKind.QUEUED, RowKind.NOT_IN_ROMM)

    /** Of several emulators' states of one save, the first of these is shown. The others count as the same. */
    private val URGENCY =
        listOf(
            RowKind.UPLOADED,
            RowKind.NOT_IN_ROMM,
            RowKind.QUEUED,
            RowKind.WAITING,
            RowKind.FAILED,
            RowKind.UPLOADING,
        ).reversed()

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
                    slot = it.slot,
                    conflict = it.key,
                )
            }
        val cores =
            records.openCoreQuestions.filterKeys { matches[it.path] !is MatchResult.Several }.map { (key, choices) ->
                StatusRow(
                    path = key.path,
                    pkg = key.pkg,
                    title = title(key.path, matches[key.path]),
                    emulator = nameOf(key.pkg),
                    kind = RowKind.WHICH_CORE,
                    candidates = choices.size,
                )
            }
        return (which + cores + records.unclaimed.map { whichSave(it, nameOf(it.pkg)) } + conflicts).sortedWith(
            compareBy<StatusRow> { it.title.lowercase() }.thenBy {
                it.slot
                    ?: -1
            },
        )
    }

    private fun whichSave(
        save: CardSave,
        emulator: String,
    ) = StatusRow(
        path = "${save.layout}/${save.platform}/${save.name}",
        pkg = save.pkg,
        title = save.shownName,
        emulator = emulator,
        kind = RowKind.WHICH_SAVE,
        cardSaves = listOf(save),
    )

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
        val pulled = record.pulledAtMs?.takeIf { it > (record.sentAtMs ?: Long.MIN_VALUE) }
        val kind =
            when {
                key in activity.uploading -> RowKind.UPLOADING
                retry != null -> RowKind.WAITING
                record.problem != null -> RowKind.FAILED
                match == MatchResult.NotInRomm -> RowKind.NOT_IN_ROMM
                key.pkg in activity.queued -> RowKind.QUEUED
                pulled != null -> RowKind.DOWNLOADED
                record.hasSynced -> RowKind.UPLOADED
                else -> RowKind.QUEUED
            }
        val retryAt = if (kind == RowKind.FAILED) activity.nextCheckMs else retry
        return StatusRow(
            path = key.path,
            pkg = key.pkg,
            title = title(key.path, match),
            emulator = emulator,
            kind = kind,
            atMs = pulled ?: record.sentAtMs,
            retryAtMs = retryAt,
            problem = record.problem.takeIf { kind == RowKind.FAILED },
        )
    }

    private fun title(
        path: String,
        match: MatchResult?,
    ) = gameTitle((match as? MatchResult.Matched)?.rom, path)
}

private val LeftOut.reason: NotBackedUp
    get() =
        when (this) {
            LeftOut.NO_ID -> NotBackedUp.NO_ID
            LeftOut.HISTORY_UNREADABLE -> NotBackedUp.HISTORY_UNREADABLE
            LeftOut.NO_CORE_INFO -> NotBackedUp.NO_CORE_INFO
            LeftOut.SHARED_FOLDER -> NotBackedUp.SHARED_FOLDER
            LeftOut.SHARED_NAME -> NotBackedUp.SHARED_NAME
            LeftOut.NO_CORE_FOLDER -> NotBackedUp.NO_CORE_FOLDER
            LeftOut.NEWER_IN_APP -> NotBackedUp.NEWER_IN_APP
            LeftOut.OTHER_FORMAT -> NotBackedUp.OTHER_FORMAT
            LeftOut.NO_CARD -> NotBackedUp.NO_CARD
            LeftOut.ARCHIVE -> NotBackedUp.ARCHIVE
        }
