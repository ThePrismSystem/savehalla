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
        RowKind.WHICH_GAME,
        RowKind.WHICH_CORE,
        RowKind.WHICH_SAVE,
        RowKind.WHICH_SAVES,
        RowKind.CONFLICT,
        -> Tokens.NeedsAnswer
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
        RowKind.WHICH_GAME,
        RowKind.WHICH_CORE,
        RowKind.WHICH_SAVE,
        RowKind.WHICH_SAVES,
        RowKind.CONFLICT,
        ->
            shortQuestion(
                row,
            )
        RowKind.UPLOADED, RowKind.DOWNLOADED ->
            if (row.notCopied.isEmpty()) {
                stringResource(R.string.state_synced, row.atMs?.let { time(it, now) }.orEmpty()).trim()
            } else {
                stringResource(R.string.state_not_copied)
            }
        RowKind.UPLOADING -> stringResource(R.string.state_uploading)
        RowKind.WAITING -> stringResource(R.string.state_waiting)
        RowKind.QUEUED -> stringResource(R.string.state_queued)
        RowKind.FAILED -> stringResource(R.string.state_failed)
        RowKind.NOT_IN_ROMM, RowKind.LEFT_OUT -> stringResource(shortReason(row.reason))
        RowKind.ONLY_IN_ROMM -> stringResource(R.string.state_only_in_romm)
    }

@Composable
private fun shortQuestion(row: StatusRow): String =
    when (row.kind) {
        RowKind.WHICH_GAME -> pluralStringResource(R.plurals.state_which_game, row.candidates, row.candidates)
        RowKind.WHICH_CORE -> stringResource(R.string.state_which_core)
        RowKind.WHICH_SAVE -> stringResource(R.string.state_which_save)
        RowKind.WHICH_SAVES -> stringResource(R.string.state_which_saves)
        else ->
            row.slot?.let { stringResource(R.string.state_conflict_slot, it) }
                ?: stringResource(R.string.state_conflict)
    }

private fun shortReason(reason: NotBackedUp?): Int =
    when (reason) {
        NotBackedUp.NO_ID -> R.string.reason_no_id
        NotBackedUp.HISTORY_UNREADABLE -> R.string.reason_history
        NotBackedUp.NO_CORE_INFO -> R.string.reason_no_core_info
        NotBackedUp.SHARED_FOLDER -> R.string.reason_shared_folder
        NotBackedUp.NO_CORE_FOLDER -> R.string.reason_no_core_folder
        NotBackedUp.NEWER_IN_APP -> R.string.reason_newer_in_app
        NotBackedUp.OTHER_FORMAT -> R.string.reason_other_format
        NotBackedUp.NO_CARD -> R.string.reason_no_card
        NotBackedUp.ARCHIVE -> R.string.reason_archive
        NotBackedUp.NO_CORE -> R.string.reason_no_core
        NotBackedUp.EMULATOR_OFF -> R.string.reason_emulator_off
        NotBackedUp.CARD_SAVE -> R.string.reason_card_save
        NotBackedUp.NOT_IN_ROMM, null -> R.string.reason_not_in_romm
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
