package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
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
}

/** One notification for the player: [name] is the game's or the emulator's, [detail] what went wrong. */
data class Attention(
    val kind: AttentionKind,
    val name: String?,
    val detail: String? = null,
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
        which?.let { Attention(AttentionKind.WHICH_GAME, File(it).name) },
        after.newError(before)?.let { (path, error) -> Attention(AttentionKind.UPLOAD_FAILED, File(path).name, error) },
        conflict?.let { Attention(AttentionKind.CONFLICT, File(it).name) },
        deferred.firstOrNull()?.let { Attention(AttentionKind.NEWER_IN_ROMM, File(it).name) },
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
    return listOfNotNull(signedOut) + waiting.map { Attention(AttentionKind.CONFLICT, titleOf(it.first)) }
}
