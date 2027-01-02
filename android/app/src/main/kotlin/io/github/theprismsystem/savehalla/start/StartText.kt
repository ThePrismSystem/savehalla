package io.github.theprismsystem.savehalla.start

import androidx.annotation.StringRes
import io.github.theprismsystem.savehalla.R

/** The string [id] with what goes in its place, for the player. */
data class StartText(
    @StringRes val id: Int,
    val detail: String = "",
)

/** [text] for the notification, which can't point at a button. */
fun LaunchResult.noticeText(): StartText? =
    if (this == LaunchResult.NeedsTap) StartText(R.string.helper_needs_tap) else text()

/** Why the helper doesn't run and what the player can do, the same in setup and on the screens. */
fun LaunchResult.text(): StartText? =
    when (this) {
        is LaunchResult.Running -> null
        LaunchResult.NoRoot -> StartText(R.string.helper_no_root)
        LaunchResult.Denied -> StartText(R.string.helper_denied)
        is LaunchResult.Failed -> StartText(R.string.helper_failed, reason)
        is LaunchResult.NoReply -> StartText(R.string.helper_no_reply)
        is LaunchResult.NameTaken -> StartText(R.string.helper_name_taken, app)
        is LaunchResult.NeedsPlayer -> StartText(R.string.setup_script_steps, path)
        LaunchResult.NeedsTap -> StartText(R.string.helper_needs_tap_here)
    }
