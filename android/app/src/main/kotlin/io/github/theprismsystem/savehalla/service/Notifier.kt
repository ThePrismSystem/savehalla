package io.github.theprismsystem.savehalla.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.bundleOf
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.status.Attention
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.core.status.Unsettled
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.noticeText
import io.github.theprismsystem.savehalla.work.notice

/** SaveHalla's notifications: the quiet ongoing status, and the ones that need the player. */
@DeviceOnly
class Notifier(
    private val context: Context,
) {
    fun createChannels() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(
                    STATUS,
                    context.getString(R.string.channel_status),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.channel_status_desc)
                },
                NotificationChannel(
                    ATTENTION,
                    context.getString(R.string.channel_attention),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.channel_attention_desc)
                },
            ),
        )
    }

    /** The ongoing notification the status service shows. */
    fun status(summary: Summary): Notification =
        builder(STATUS)
            .setContentTitle(context.summaryText(summary))
            .setOngoing(true)
            .setSilent(true)
            .build()

    fun showStatus(summary: Summary) = post(STATUS_ID, status(summary))

    /** Shown while an upload runs as expedited work on Android 11. */
    fun expedited(): Notification =
        builder(STATUS).setContentTitle(context.getString(R.string.notif_expedited)).setSilent(true).build()

    /** Shown while a [game] file RomM lacks is sent. */
    fun uploadingGame(game: String): Notification =
        builder(STATUS)
            .setContentTitle(context.getString(R.string.notif_uploading, game))
            .setOngoing(true)
            .setSilent(true)
            .build()

    /**
     * [game] names the game, for the kinds about one game. What [detail] holds depends on the kind:
     * - UPLOAD_FAILED: what RomM answered
     * - HELPER_REFUSED: what the helper did
     * - HELPER_STOPPED, HELPER_START_SCRIPT, HELPER_NAME_TAKEN: the whole text, see [helperStopped]
     *
     * [about] is as in [Attention.about].
     */
    fun attention(
        kind: AttentionKind,
        game: String?,
        detail: String? = null,
        about: String? = null,
    ) {
        val (title, text) =
            when (kind) {
                AttentionKind.HELPER_STOPPED, AttentionKind.HELPER_START_SCRIPT, AttentionKind.HELPER_NAME_TAKEN ->
                    string(R.string.notif_helper_stopped_title) to
                        (detail ?: string(R.string.notif_helper_stopped_text))
                AttentionKind.SIGNED_OUT ->
                    string(R.string.notif_signed_out_title) to
                        string(R.string.notif_signed_out_text)
                AttentionKind.WHICH_GAME ->
                    string(R.string.notif_which_title) to
                        context.getString(R.string.notif_which_text, game.orEmpty())
                AttentionKind.UPLOAD_FAILED ->
                    context.getString(R.string.notif_failed_title, game.orEmpty()) to
                        context.getString(R.string.notif_failed_text, detail.orEmpty())
                AttentionKind.CONFLICT, AttentionKind.NEWER_IN_ROMM, AttentionKind.WHICH_SAVES ->
                    context.savesText(kind, game.orEmpty())
                AttentionKind.SYNC_FAILED ->
                    context.getString(R.string.notif_sync_failed_title, game.orEmpty()) to
                        context.getString(R.string.notif_failed_text, detail.orEmpty())
                AttentionKind.EMULATOR_NOTE ->
                    context.getString(R.string.notif_emulator_note_title, game.orEmpty()) to detail.orEmpty()
                AttentionKind.NEEDS_PROFILE ->
                    string(R.string.notif_profile_title) to
                        context.getString(R.string.notif_profile_text, game.orEmpty())
                AttentionKind.STORE_RESET ->
                    string(R.string.notif_store_reset_title) to
                        context.getString(R.string.notif_store_reset_text, detail.orEmpty())
                AttentionKind.HELPER_REFUSED ->
                    string(R.string.notif_helper_refused_title) to
                        context.getString(R.string.notif_helper_refused_text, detail.orEmpty())
            }
        val id = ATTENTION_ID + kind.ordinal
        val serial = SystemClock.elapsedRealtimeNanos()
        val shown =
            builder(ATTENTION)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .addExtras(bundleOf(ABOUT to about, SERIAL to serial))
                .build()
        synchronized(posted) {
            posted[id] = serial
            post(id, shown)
        }
    }

    /** Says that the helper doesn't run, why, and what to do. */
    fun helperStopped(problem: LaunchResult) =
        attention(problem.notice(), null, problem.noticeText()?.let { context.getString(it.id, it.detail) })

    private fun builder(channel: String) =
        NotificationCompat
            .Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )

    private fun post(
        id: Int,
        notification: Notification,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun string(id: Int) = context.getString(id)

    companion object {
        const val STATUS = "status"
        const val ATTENTION = "attention"
        const val STATUS_ID = 1
        const val EXPEDITED_ID = 2
        const val GAME_UPLOAD_ID = 3
        internal const val ATTENTION_ID = 10

        /** The extra with what a notification is about, as [Attention.about]. */
        internal const val ABOUT = "savehalla.about"

        /** The extra that tells one notification from the next with its ID. */
        internal const val SERIAL = "savehalla.serial"

        /** The last [SERIAL] of each ID. Also the lock for it, which nothing that reads a store may hold. */
        internal val posted = HashMap<Int, Long>()
    }
}

@DeviceOnly
private fun Context.summaryText(summary: Summary): String =
    when (summary) {
        Summary.AllInRomm -> getString(R.string.notif_all_in_romm)
        is Summary.Uploading -> getString(R.string.notif_uploading, summary.games.joinToString(", "))
        is Summary.Checking -> getString(R.string.notif_checking)
        is Summary.Scanning ->
            resources.getQuantityString(R.plurals.status_scanning, summary.games, summary.games)
        is Summary.Waiting -> getString(R.string.notif_waiting)
        is Summary.NeedsAnswer ->
            resources.getQuantityString(R.plurals.status_needs_answer, summary.count, summary.count)
        is Summary.Failing ->
            resources.getQuantityString(R.plurals.status_failing, summary.count, summary.count)
        is Summary.Noted ->
            resources.getQuantityString(R.plurals.status_noted, summary.count, summary.count)
        is Summary.LeftOut ->
            resources.getQuantityString(R.plurals.status_left_out, summary.count, summary.count)
        Summary.HelperStopped -> getString(R.string.notif_helper_stopped_title)
        Summary.NoFilesAccess -> getString(R.string.status_no_files_access)
        Summary.SignedOut -> getString(R.string.notif_signed_out_title)
        Summary.Empty -> getString(R.string.status_empty)
    }

/** The title and the text about the saves of [game]. */
@DeviceOnly
private fun Context.savesText(
    kind: AttentionKind,
    game: String,
): Pair<String, String> {
    val (title, text) =
        when (kind) {
            AttentionKind.CONFLICT -> R.string.conflict_title to R.string.notif_conflict_text
            AttentionKind.NEWER_IN_ROMM -> R.string.notif_newer_title to R.string.notif_newer_text
            else -> R.string.notif_saves_title to R.string.notif_saves_text
        }
    return getString(title) to getString(text, game)
}

/** Shows each of [all]. */
@DeviceOnly
fun Notifier.attention(all: List<Attention>) = all.forEach { attention(it.kind, it.name, it.detail, it.about) }

/**
 * Takes away the notifications whose problem is solved. [now] is read after the notifications, so it knows
 * of all they tell of. One that took another's place meanwhile stays.
 */
@DeviceOnly
fun Context.clearSettled(now: () -> Unsettled) {
    val manager = getSystemService(NotificationManager::class.java)
    val ids = AttentionKind.entries.map { Notifier.ATTENTION_ID + it.ordinal }
    val shown = manager.activeNotifications.filter { it.id in ids }.ifEmpty { return }
    val unsettled = now()
    shown.forEach {
        val extras = it.notification.extras
        val kind = AttentionKind.entries[it.id - Notifier.ATTENTION_ID]
        if (!unsettled.isSettled(kind, extras.getString(Notifier.ABOUT), it.postTime)) return@forEach
        synchronized(Notifier.posted) {
            val last = Notifier.posted[it.id]
            if (last == null || last == extras.getLong(Notifier.SERIAL)) manager.cancel(it.id)
        }
    }
}
