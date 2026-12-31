package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.match.MatchedBy
import io.github.theprismsystem.savehalla.core.status.NotBackedUp
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.upload.UploadNote
import io.github.theprismsystem.savehalla.ui.theme.Tokens

internal fun colorOf(kind: RowKind): Color =
    when (kind) {
        RowKind.WHICH_GAME, RowKind.CONFLICT -> Tokens.NeedsAnswer
        RowKind.FAILED -> Tokens.Error
        else -> Tokens.TextSecondary
    }

/** How the saves of [row] stand, short enough for its line. */
@Composable
internal fun shortState(
    row: StatusRow,
    now: Long,
): String =
    when (row.kind) {
        RowKind.WHICH_GAME -> pluralStringResource(R.plurals.state_which_game, row.candidates, row.candidates)
        RowKind.UPLOADED, RowKind.DOWNLOADED ->
            stringResource(R.string.state_synced, row.atMs?.let { time(it, now) }.orEmpty()).trim()
        RowKind.UPLOADING -> stringResource(R.string.state_uploading)
        RowKind.WAITING -> stringResource(R.string.state_waiting)
        RowKind.QUEUED -> stringResource(R.string.state_queued)
        RowKind.FAILED -> stringResource(R.string.state_failed)
        RowKind.NOT_IN_ROMM, RowKind.LEFT_OUT -> stringResource(shortReason(row.reason))
        RowKind.CONFLICT ->
            row.slot?.let { stringResource(R.string.state_conflict_slot, it) }
                ?: stringResource(R.string.state_conflict)
    }

private fun shortReason(reason: NotBackedUp?): Int =
    when (reason) {
        NotBackedUp.NO_ID -> R.string.reason_no_id
        NotBackedUp.HISTORY_UNREADABLE -> R.string.reason_history
        NotBackedUp.NO_CORE_INFO -> R.string.reason_no_core_info
        NotBackedUp.SHARED_FOLDER -> R.string.reason_shared_folder
        NotBackedUp.NO_CORE -> R.string.reason_no_core
        NotBackedUp.NOT_IN_ROMM, null -> R.string.reason_not_in_romm
    }

/** What the state of [row] means for the player's save, in full. */
@Composable
internal fun fullState(
    row: StatusRow,
    now: Long,
): String =
    when (row.kind) {
        RowKind.WHICH_GAME -> pluralStringResource(R.plurals.detail_which_game, row.candidates, row.candidates)
        RowKind.CONFLICT ->
            row.slot?.let { stringResource(R.string.detail_conflict_slot, it) }
                ?: stringResource(R.string.detail_conflict)
        RowKind.UPLOADED, RowKind.DOWNLOADED -> stringResource(R.string.detail_synced)
        RowKind.UPLOADING -> stringResource(R.string.detail_uploading)
        RowKind.WAITING -> stringResource(R.string.detail_waiting)
        RowKind.QUEUED -> stringResource(R.string.detail_queued)
        RowKind.FAILED ->
            row.retryAtMs?.let { stringResource(R.string.detail_failed_retry, time(it, now)) }
                ?: stringResource(R.string.detail_failed)
        RowKind.NOT_IN_ROMM, RowKind.LEFT_OUT -> stringResource(fullReason(row.reason))
    }

private fun fullReason(reason: NotBackedUp?): Int =
    when (reason) {
        NotBackedUp.NO_ID -> R.string.games_no_id
        NotBackedUp.HISTORY_UNREADABLE -> R.string.games_history_unreadable
        NotBackedUp.NO_CORE_INFO -> R.string.games_no_core_info
        NotBackedUp.SHARED_FOLDER -> R.string.games_shared_folder
        NotBackedUp.NO_CORE -> R.string.games_no_core
        NotBackedUp.NOT_IN_ROMM, null -> R.string.game_not_in_romm_detail
    }

/** What stands in the way of the game itself going to RomM. */
@Composable
internal fun uploadText(row: StatusRow): String? =
    when (val note = row.upload) {
        UploadNote.WaitingForScan -> stringResource(R.string.upload_waiting_for_scan, row.title)
        is UploadNote.NoPlatform -> stringResource(R.string.upload_no_platform, note.platform, row.title)
        is UploadNote.Failed ->
            stringResource(
                if (note.again) R.string.upload_failed_again else R.string.upload_failed,
                row.title,
                note.reason,
            )
        null -> null
    }

/** How SaveHalla found the RomM game that [row] is. */
@Composable
internal fun foundBy(row: StatusRow): String? =
    when (row.matchedBy) {
        MatchedBy.HASH -> stringResource(R.string.found_by_file)
        MatchedBy.ID -> stringResource(R.string.found_by_id, row.titleId)
        MatchedBy.TITLE -> stringResource(R.string.found_by_title)
        MatchedBy.ANSWER -> stringResource(R.string.found_by_answer)
        null -> null
    }
