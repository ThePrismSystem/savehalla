package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.core.start.StartFile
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

/**
 * Whether the status service leaves the next start to the player. After a refusal, su would ask them again, maybe
 * over a game. That also holds while a start file waits for them, which is [StartFile.KEPT_MS] at most.
 * Any other try asks nobody anything, and the root service or su can come back by itself.
 */
internal fun LaunchResult.waitsForPlayer(): Boolean = this == LaunchResult.Denied || this is LaunchResult.NeedsPlayer

/** Whether the start file is another way for the player to start the helper, after root didn't work. */
internal fun LaunchResult.offersStartFile(): Boolean =
    when (this) {
        LaunchResult.NoRoot, LaunchResult.Denied, is LaunchResult.Failed, is LaunchResult.NoReply -> true
        // No starter helps against an app with the helper's name. The rest are about the start file already.
        is LaunchResult.NameTaken, is LaunchResult.NeedsPlayer, LaunchResult.NeedsTap, is LaunchResult.Running -> false
    }

/**
 * What keeps the helper from running after this start, with [before] from the start before it. Null when it
 * runs. A start the player didn't ask for, which is [byPlayer], doesn't take away the steps for a start file
 * that still waits.
 */
internal fun LaunchResult.problemAfter(
    before: LaunchResult?,
    byPlayer: Boolean,
): LaunchResult? =
    when {
        this is LaunchResult.Running -> null
        before is LaunchResult.NeedsPlayer && !byPlayer -> before
        else -> this
    }

/**
 * Whether this start shows that the start file works here: the player was to run it, as [before] says, and the
 * helper came from it. A helper from the firmware's boot script alone doesn't show that the player wants that.
 */
internal fun LaunchResult.provesStartFile(before: LaunchResult?): Boolean =
    before is LaunchResult.NeedsPlayer && this is LaunchResult.Running && hello.starter == StartFile.STARTER

/** Whether to tell the player of this problem: once, after [told], and again when they asked for the start. */
internal fun LaunchResult.isNews(
    told: LaunchResult?,
    byPlayer: Boolean,
): Boolean = byPlayer || this != told
