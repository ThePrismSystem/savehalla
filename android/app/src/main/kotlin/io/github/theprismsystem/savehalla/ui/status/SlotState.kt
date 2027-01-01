package io.github.theprismsystem.savehalla.ui.status

import io.github.theprismsystem.savehalla.core.status.RowKind

/**
 * What one side holds: the latest save, nothing, a save on its way, a failed upload, a question for the player,
 * or a save that stays where it is.
 */
enum class SlotState { FILLED, EMPTY, WAITING, ERROR, NEEDS_ANSWER, QUIET }

/** The states of the device and of RomM for a row of this kind. */
fun slotsOf(kind: RowKind): Pair<SlotState, SlotState> =
    when (kind) {
        RowKind.UPLOADED, RowKind.DOWNLOADED -> SlotState.FILLED to SlotState.FILLED
        RowKind.UPLOADING, RowKind.WAITING, RowKind.QUEUED -> SlotState.FILLED to SlotState.WAITING
        RowKind.FAILED -> SlotState.FILLED to SlotState.ERROR
        RowKind.NOT_IN_ROMM, RowKind.LEFT_OUT -> SlotState.QUIET to SlotState.EMPTY
        RowKind.ONLY_IN_ROMM -> SlotState.EMPTY to SlotState.FILLED
        RowKind.WHICH_GAME, RowKind.WHICH_CORE, RowKind.WHICH_SAVE, RowKind.WHICH_SAVES, RowKind.CONFLICT ->
            SlotState.FILLED to
                SlotState.NEEDS_ANSWER
    }
