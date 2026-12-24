package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.service.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult

/**
 * What to tell the player after starting the helper, with its detail: nothing when it runs, the
 * start file to run when that's the only way, and otherwise that it isn't running.
 */
internal fun LaunchResult.notice(): Pair<AttentionKind, String?>? =
    when (this) {
        is LaunchResult.Running -> null
        is LaunchResult.NeedsPlayer -> AttentionKind.HELPER_START_SCRIPT to path
        else -> AttentionKind.HELPER_STOPPED to null
    }
