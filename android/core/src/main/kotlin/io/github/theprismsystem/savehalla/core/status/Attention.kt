package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.withEmulatorError
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.settings.Account
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.ShareRecords
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import java.io.File

enum class AttentionKind {
    HELPER_STOPPED,
    SIGNED_OUT,
    WHICH_GAME,
    UPLOAD_FAILED,
    CONFLICT,
    NEWER_IN_ROMM,
    HELPER_START_SCRIPT,
    SYNC_FAILED,
    NEEDS_PROFILE,
    STORE_RESET,
    HELPER_REFUSED,
    HELPER_NAME_TAKEN,

    /** The sync finished, but the emulator needs a look. */
    EMULATOR_NOTE,

    /** Emulators that are to have the same save of a game have different ones. */
    WHICH_SAVES,
}

/**
 * One notification for the player: [name] is the game's or the emulator's, [detail] what went wrong.
 * [about] is the game's path or the emulator's package, to know later whether it's settled.
 */
data class Attention(
    val kind: AttentionKind,
    val name: String?,
    val detail: String? = null,
    val about: String? = null,
)

/**
 * What a run asks the player to settle, one of each kind, naming the first game: [which] game a file is
 * when that's new, then what went wrong or came up between the records [before] and [after] the run.
 */
fun SyncResult.Ran.attention(
    before: SyncRecords,
    after: SyncRecords,
    which: String?,
): List<Attention> {
    val conflict =
        after.conflicts.values
            .firstOrNull { it.key !in before.conflicts }
            ?.path
    return listOfNotNull(
        which?.let { Attention(AttentionKind.WHICH_GAME, File(it).name, about = it) },
        after.newError(before)?.let { (path, error) ->
            Attention(AttentionKind.UPLOAD_FAILED, File(path).name, error, path)
        },
        conflict?.let { Attention(AttentionKind.CONFLICT, File(it).name, about = it) },
        deferred.firstOrNull()?.let { Attention(AttentionKind.NEWER_IN_ROMM, File(it).name, about = it) },
    )
}

/** A game that failed for a reason it hadn't failed for [before], with that reason. */
private fun SyncRecords.newError(before: SyncRecords): Pair<String, String>? =
    games.entries.firstNotNullOfOrNull { (key, record) ->
        val known =
            before.games[key]
                ?.errors
                ?.all
                .orEmpty()
        record.errors.all
            .firstOrNull { it !in known }
            ?.let { key.path to it }
    }

/**
 * What the player hears of the pulls a launch popup's answer asked for. That is that RomM refused
 * the sign-in, and each game whose save didn't come down and now waits as a conflict. [titleOf]
 * names the games.
 */
fun List<Pair<LaunchOffer, PullOutcome>>.attention(titleOf: (LaunchOffer) -> String?): List<Attention> {
    val signedOut = Attention(AttentionKind.SIGNED_OUT, null).takeIf { any { it.second == PullOutcome.SignedOut } }
    val waiting = filter { it.second != PullOutcome.Pulled && it.second != PullOutcome.SignedOut }
    return listOfNotNull(signedOut) +
        waiting.map {
            Attention(AttentionKind.CONFLICT, titleOf(it.first), about = it.first.target.game.path)
        }
}

/** What tells whether a notification still needs the player. */
class Unsettled(
    private val settings: Settings,
    private val records: SyncRecords,
    private val pending: PendingAnswers,
    private val helperRunning: Boolean,
    private val shares: ShareRecords = ShareRecords(),
) {
    /**
     * Whether the notification of [kind] about [about], shown at [shownAtMs], has nothing left to say. One
     * that is about nothing known, as from an older version, stays until the player clears it.
     */
    fun isSettled(
        kind: AttentionKind,
        about: String?,
        shownAtMs: Long,
    ): Boolean =
        when (kind) {
            AttentionKind.SIGNED_OUT -> settings.account is Account.SignedIn
            AttentionKind.HELPER_STOPPED, AttentionKind.HELPER_START_SCRIPT, AttentionKind.HELPER_NAME_TAKEN ->
                helperRunning
            else -> about != null && isSettledFor(kind, about, shownAtMs)
        }

    private fun isSettledFor(
        kind: AttentionKind,
        about: String,
        shownAtMs: Long,
    ): Boolean =
        when (kind) {
            AttentionKind.WHICH_GAME -> pending.emulatorOf(about) == null
            AttentionKind.UPLOAD_FAILED -> recordsOf(about).none { it.problem != null }
            AttentionKind.CONFLICT -> !hasConflict(about)
            AttentionKind.NEWER_IN_ROMM ->
                !hasConflict(about) && recordsOf(about).any { (it.syncedAtMs ?: Long.MIN_VALUE) > shownAtMs }
            AttentionKind.SYNC_FAILED, AttentionKind.EMULATOR_NOTE ->
                records.emulatorErrors[about]?.kind != kind || about !in settings.watched
            AttentionKind.NEEDS_PROFILE ->
                about !in settings.watched ||
                    settings.profiles[about] in records.profileChoices[about].orEmpty() ||
                    about !in records.profileChoices
            AttentionKind.WHICH_SAVES -> about !in shares.openQuestions(settings)
            // The others tell of something that happened, which nothing undoes.
            else -> false
        }

    private fun recordsOf(path: String) =
        records.games.filterKeys { it.path == path && it.pkg in settings.watched }.values

    private fun hasConflict(path: String) =
        records.conflicts.values.any { it.path == path && it.pkg in settings.watched }
}

/** How the player hears of this. */
val EmulatorError.kind: AttentionKind get() = if (ran) AttentionKind.EMULATOR_NOTE else AttentionKind.SYNC_FAILED

/** Notes [error] for [pkg], and returns how to tell the player, or null when they were told before. */
fun JsonFileStore<SyncRecords>.noteError(
    pkg: String,
    error: EmulatorError,
): AttentionKind? {
    var isNew = false
    update { all -> all.withEmulatorError(pkg, error).also { isNew = it.second }.first }
    return error.kind.takeIf { isNew }
}

/** When the game's save last went up or came down. */
private val GameRecord.syncedAtMs: Long? get() = listOfNotNull(uploadedAtMs, pulledAtMs).maxOrNull()
