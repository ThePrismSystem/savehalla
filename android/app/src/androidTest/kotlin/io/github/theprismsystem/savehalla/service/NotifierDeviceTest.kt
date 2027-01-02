package io.github.theprismsystem.savehalla.service

import android.app.Notification
import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.status.Unsettled
import io.github.theprismsystem.savehalla.start.LaunchResult
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class NotifierDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifier = Notifier(context)

    @Before
    fun allowNotifications() {
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            "android.permission.POST_NOTIFICATIONS",
        )
        notifier.createChannels()
        manager.cancelAll()
    }

    @After
    fun clear() = manager.cancelAll()

    private fun titles() = manager.activeNotifications.map { it.notification.extras.getString("android.title") }.toSet()

    private fun awaitTitles(vararg ids: Int) {
        val wanted = ids.map(context::getString).toSet()
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (titles() != wanted && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MS)
        assertEquals(wanted, titles())
    }

    private fun clearWith(vararg open: String) = context.clearSettled { unsettled(*open) }

    private fun unsettled(vararg open: String) =
        Unsettled(Settings(), SyncRecords(), PendingAnswers(mapOf("org.emu" to open.toList())), false)

    @Test
    fun anAnsweredQuestionsNotificationGoes() {
        notifier.attention(AttentionKind.WHICH_GAME, "a.iso", about = "/g/a.iso")
        notifier.attention(AttentionKind.HELPER_STOPPED, null)
        awaitTitles(R.string.notif_which_title, R.string.notif_helper_stopped_title)
        clearWith("/g/a.iso")
        awaitTitles(R.string.notif_which_title, R.string.notif_helper_stopped_title)
        clearWith()
        awaitTitles(R.string.notif_helper_stopped_title)
    }

    @Test
    fun aQuestionAskedWhileTheOldOneIsClearedStays() {
        notifier.attention(AttentionKind.WHICH_GAME, "a.iso", about = "/g/a.iso")
        awaitTitles(R.string.notif_which_title)
        context.clearSettled {
            unsettled().also { notifier.attention(AttentionKind.WHICH_GAME, "b.iso", about = "/g/b.iso") }
        }
        // Android handles these in order, so a wrong removal of the question has happened by the time this one shows.
        notifier.attention(AttentionKind.HELPER_STOPPED, null)
        awaitTitles(R.string.notif_which_title, R.string.notif_helper_stopped_title)
    }

    @Test
    fun aStoppedHelpersNotificationHoldsTheWholeReason() {
        notifier.helperStopped(LaunchResult.NeedsPlayer(StartFile.PATH))
        awaitTitles(R.string.notif_helper_stopped_title)
        val shown =
            manager.activeNotifications
                .single()
                .notification.extras
        assertEquals(
            context.getString(R.string.setup_script_steps, StartFile.PATH),
            shown.getCharSequence(Notification.EXTRA_BIG_TEXT).toString(),
        )
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val POLL_MS = 50L
    }
}
