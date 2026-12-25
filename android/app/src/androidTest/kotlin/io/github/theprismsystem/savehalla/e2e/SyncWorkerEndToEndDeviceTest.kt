package io.github.theprismsystem.savehalla.e2e

import android.app.Notification
import android.app.NotificationManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** The sync run when RomM can't be reached, and when RomM has revoked this device's token. */
@RunWith(AndroidJUnit4::class)
class SyncWorkerEndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val e2e = EndToEnd(rule)
    private val work by lazy { WorkManager.getInstance(e2e.app) }

    @After
    fun cleanUp() = e2e.cleanUp()

    @Test
    fun aFirstSyncWithRommDownIsTriedAgain() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            val before = runs().map { it.id }.toSet()
            // Setup doesn't read RomM's games, so this run has no copy of them to match against.
            offline { e2e.playOnce() }

            val slot =
                e2e.graph.settings
                    .read()
                    .let { it.uploadSlot(checkNotNull(it.deviceId)) }
            e2e.uploaded(romm, romm.romId(DISC), slot)
            // This test's run, done on a later attempt.
            e2e.await("the retry to succeed") {
                runs().any { it.id !in before && it.state == WorkInfo.State.SUCCEEDED && it.runAttemptCount > 0 }
            }
        }
    }

    @Test
    fun anUploadRommMissesWaitsAndIsTriedAgain() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            val romId = romm.romId(DISC)
            val slot =
                e2e.graph.settings
                    .read()
                    .let { it.uploadSlot(checkNotNull(it.deviceId)) }
            e2e.playOnce()
            e2e.uploaded(romm, romId, slot)

            offline {
                e2e.playOnce()
                e2e.await("the game to wait for RomM", UPLOAD_TIMEOUT_MS) { waiting()?.contains(GAME) == true }
            }
            e2e.await("the second save in RomM", UPLOAD_TIMEOUT_MS) {
                romm.saves(romId).count { it.optString("slot") == slot } == 2
            }
            e2e.await("the game to stop waiting") { waiting() == null }
        }
    }

    @Test
    fun aRevokedTokenSignsOutWithoutUploading() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            romm.revokeTokens(
                checkNotNull(
                    e2e.graph.settings
                        .read()
                        .deviceId,
                ),
            )
            e2e.playOnce()

            e2e.await("the sign-out", UPLOAD_TIMEOUT_MS) {
                e2e.graph.settings
                    .read()
                    .signedOut
            }
            val title = e2e.text(R.string.notif_signed_out_title)
            e2e.await("the signed-out notification") {
                e2e.app
                    .getSystemService(NotificationManager::class.java)
                    .activeNotifications
                    .any {
                        it.notification.extras
                            .getCharSequence(Notification.EXTRA_TITLE)
                            ?.toString() == title
                    }
            }
            assertEquals(emptyList(), romm.saves(romm.romId(DISC)).map { it.getInt("id") })
        }
    }

    /** The game the stand-in's run is waiting to upload, if any. */
    private fun waiting() =
        e2e.graph.waiting
            .read()
            .byEmulator[STAND_IN_PACKAGE]

    private fun runs() = work.getWorkInfosByTag(SyncEmulatorWorker.tag(STAND_IN_PACKAGE)).get()

    /**
     * Runs [play] with RomM at a port nothing listens on, as when it's down or the network is gone,
     * and waits for the sync to be queued again with a run counted; then puts RomM back.
     */
    private fun offline(play: () -> Unit) {
        val server =
            e2e.graph.settings
                .read()
                .serverUrl
        e2e.graph.settings.update { it.copy(serverUrl = UNREACHABLE) }
        try {
            play()
            e2e.await("the sync to wait for another try", UPLOAD_TIMEOUT_MS) {
                runs().any { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount >= 1 }
            }
        } finally {
            e2e.graph.settings.update { it.copy(serverUrl = server) }
        }
    }

    private companion object {
        const val UNREACHABLE = "http://10.0.2.2:9"
    }
}
