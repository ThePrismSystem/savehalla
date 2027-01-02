package io.github.theprismsystem.savehalla.ui.status

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.GameDetails
import io.github.theprismsystem.savehalla.core.status.NotBackedUp
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow

/** What the state of [row] means for the player's save, in full. */
@Composable
internal fun fullState(
    row: StatusRow,
    state: StatusUiState,
    details: GameDetails,
): String =
    when (row.kind) {
        RowKind.WHICH_GAME,
        RowKind.WHICH_CORE,
        RowKind.WHICH_SAVE,
        RowKind.WHICH_SAVES,
        RowKind.CONFLICT,
        ->
            question(
                row,
            )
        RowKind.UPLOADED, RowKind.DOWNLOADED -> stringResource(syncedText(details))
        RowKind.UPLOADING -> stringResource(R.string.detail_uploading)
        RowKind.WAITING -> stringResource(R.string.detail_waiting)
        RowKind.QUEUED -> stringResource(waitsText(row), row.emulator)
        RowKind.FAILED ->
            row.retryAtMs?.let { stringResource(R.string.detail_failed_retry, time(it, state.nowMs)) }
                ?: stringResource(R.string.detail_failed)
        RowKind.NOT_IN_ROMM, RowKind.LEFT_OUT -> stringResource(fullReason(row.reason))
        RowKind.ONLY_IN_ROMM -> stringResource(awayText(row, state.pulls, details))
    }

@Composable
private fun question(row: StatusRow): String =
    when (row.kind) {
        RowKind.WHICH_GAME -> pluralStringResource(R.plurals.detail_which_game, row.candidates, row.candidates)
        RowKind.WHICH_CORE -> stringResource(R.string.detail_which_core)
        RowKind.WHICH_SAVE -> stringResource(R.string.detail_which_save)
        RowKind.WHICH_SAVES -> stringResource(R.string.detail_which_saves)
        else ->
            row.slot?.let { stringResource(R.string.detail_conflict_slot, it) }
                ?: stringResource(R.string.detail_conflict)
    }

private fun syncedText(details: GameDetails): Int =
    when {
        details.device.stateAtMs == null -> R.string.detail_synced
        details.device.saveAtMs == null -> R.string.detail_synced_state
        else -> R.string.detail_synced_both
    }

/** The reason a save here isn't in RomM yet. One that stopped the emulator's sync comes with the row. */
private fun waitsText(row: StatusRow): Int =
    when {
        row.problem != null -> R.string.detail_stopped
        row.atMs == null -> R.string.detail_not_sent
        else -> R.string.detail_queued
    }

/** How the save that only RomM has comes to this device. */
private fun awayText(
    row: StatusRow,
    pulls: Boolean,
    details: GameDetails,
): Int =
    when {
        row.candidates > 0 -> R.string.detail_away_core
        details.kept == 0 -> R.string.detail_away_unreadable
        pulls -> R.string.detail_away_two_way
        else -> R.string.detail_away
    }

private fun fullReason(reason: NotBackedUp?): Int =
    when (reason) {
        NotBackedUp.NO_ID -> R.string.games_no_id
        NotBackedUp.HISTORY_UNREADABLE -> R.string.games_history_unreadable
        NotBackedUp.NO_CORE_INFO -> R.string.games_no_core_info
        NotBackedUp.SHARED_FOLDER -> R.string.games_shared_folder
        NotBackedUp.NO_CORE_FOLDER -> R.string.games_no_core_folder
        NotBackedUp.NEWER_IN_APP -> R.string.games_newer_in_app
        NotBackedUp.OTHER_FORMAT -> R.string.games_other_format
        NotBackedUp.NO_CARD -> R.string.games_no_card
        NotBackedUp.ARCHIVE -> R.string.games_archive
        NotBackedUp.NO_CORE -> R.string.games_no_core
        NotBackedUp.EMULATOR_OFF -> R.string.games_emulator_off
        NotBackedUp.CARD_SAVE -> R.string.games_card_save
        NotBackedUp.NOT_IN_ROMM, null -> R.string.game_not_in_romm_detail
    }
