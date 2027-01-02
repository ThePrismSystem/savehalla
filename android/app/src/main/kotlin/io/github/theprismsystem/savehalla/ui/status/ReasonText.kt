package io.github.theprismsystem.savehalla.ui.status

import androidx.annotation.StringRes
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.NotBackedUp

/** Why a game isn't backed up: [short] for its row, and [full] for its details, with what to do. */
internal class ReasonText(
    @param:StringRes val short: Int,
    @param:StringRes val full: Int,
)

internal val REASON_TEXTS =
    mapOf(
        NotBackedUp.NO_ID to ReasonText(R.string.reason_no_id, R.string.games_no_id),
        NotBackedUp.HISTORY_UNREADABLE to ReasonText(R.string.reason_history, R.string.games_history_unreadable),
        NotBackedUp.NO_CORE_INFO to ReasonText(R.string.reason_no_core_info, R.string.games_no_core_info),
        NotBackedUp.SHARED_FOLDER to ReasonText(R.string.reason_shared_folder, R.string.games_shared_folder),
        NotBackedUp.NO_CORE_FOLDER to ReasonText(R.string.reason_no_core_folder, R.string.games_no_core_folder),
        NotBackedUp.NEWER_IN_APP to ReasonText(R.string.reason_newer_in_app, R.string.games_newer_in_app),
        NotBackedUp.OTHER_FORMAT to ReasonText(R.string.reason_other_format, R.string.games_other_format),
        NotBackedUp.NO_CARD to ReasonText(R.string.reason_no_card, R.string.games_no_card),
        NotBackedUp.ARCHIVE to ReasonText(R.string.reason_archive, R.string.games_archive),
        NotBackedUp.SHARED_NAME to ReasonText(R.string.reason_shared_name, R.string.games_shared_name),
        NotBackedUp.NO_CORE to ReasonText(R.string.reason_no_core, R.string.games_no_core),
        NotBackedUp.EMULATOR_OFF to ReasonText(R.string.reason_emulator_off, R.string.games_emulator_off),
        NotBackedUp.CARD_SAVE to ReasonText(R.string.reason_card_save, R.string.games_card_save),
        NotBackedUp.NOT_IN_ROMM to ReasonText(R.string.reason_not_in_romm, R.string.game_not_in_romm_detail),
    )

internal fun reasonText(reason: NotBackedUp?): ReasonText = REASON_TEXTS.getValue(reason ?: NotBackedUp.NOT_IN_ROMM)
