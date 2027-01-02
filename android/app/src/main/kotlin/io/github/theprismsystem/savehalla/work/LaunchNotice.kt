package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.start.LaunchResult

/** The notification about a start that didn't run the helper. */
internal fun LaunchResult.notice(): AttentionKind =
    when (this) {
        is LaunchResult.NameTaken -> AttentionKind.HELPER_NAME_TAKEN
        is LaunchResult.NeedsPlayer, LaunchResult.NeedsTap -> AttentionKind.HELPER_START_SCRIPT
        else -> AttentionKind.HELPER_STOPPED
    }

/** Whether a start that didn't run the helper may work if the sync tries again later. */
internal fun LaunchResult.worthRetrying(): Boolean = this is LaunchResult.NoReply || this is LaunchResult.Failed

/** Whether only the player can change what stopped the helper's start. Trying again would just ask them again. */
internal fun LaunchResult.waitsForPlayer(): Boolean =
    when (this) {
        LaunchResult.NoRoot, LaunchResult.Denied, is LaunchResult.NeedsPlayer, LaunchResult.NeedsTap -> true
        // The app with the helper's name can go away by itself, and a try then asks nobody anything.
        is LaunchResult.NameTaken, is LaunchResult.Failed, is LaunchResult.NoReply, is LaunchResult.Running -> false
    }

/**
 * What keeps the helper from running after this start, with [before] from the start before it. Null when it
 * runs. A start nobody asked for doesn't take away the steps for a start file that still waits.
 */
internal fun LaunchResult.problemAfter(before: LaunchResult?): LaunchResult? =
    when {
        this is LaunchResult.Running -> null
        this == LaunchResult.NeedsTap && before is LaunchResult.NeedsPlayer -> before
        else -> this
    }
