package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult

/**
 * What to tell the player after starting the helper, with its detail: nothing when it runs, the
 * start file to run when that's the only way, and otherwise that it isn't running.
 */
internal fun LaunchResult.notice(): Pair<AttentionKind, String?>? =
    when (this) {
        is LaunchResult.Running -> null
        is LaunchResult.NameTaken -> AttentionKind.HELPER_NAME_TAKEN to app
        is LaunchResult.NeedsPlayer -> AttentionKind.HELPER_START_SCRIPT to path
        else -> AttentionKind.HELPER_STOPPED to null
    }

/** Whether a start that didn't run the helper may work if the sync tries again later. */
internal fun LaunchResult.worthRetrying(): Boolean = this is LaunchResult.NoReply || this is LaunchResult.Failed
