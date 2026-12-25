package io.github.theprismsystem.savehalla.ui.status

import io.github.theprismsystem.savehalla.core.status.RowKind

/** What one side holds: a copy, nothing, a copy on its way, a failed upload, or a question for the player. */
enum class SlotState { FILLED, EMPTY, WAITING, ERROR, NEEDS_ANSWER }

/** The device and RomM slots for a row of this kind. */
fun slotsOf(kind: RowKind): Pair<SlotState, SlotState> =
    SlotState.FILLED to
        when (kind) {
            RowKind.UPLOADED, RowKind.DOWNLOADED -> SlotState.FILLED
            RowKind.UPLOADING, RowKind.WAITING, RowKind.QUEUED -> SlotState.WAITING
            RowKind.FAILED -> SlotState.ERROR
            RowKind.NOT_IN_ROMM -> SlotState.EMPTY
            RowKind.WHICH_GAME, RowKind.CONFLICT -> SlotState.NEEDS_ANSWER
        }
