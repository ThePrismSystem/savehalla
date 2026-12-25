package io.github.theprismsystem.savehalla.ui.settings

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.signin.SignInScopes
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.UploadGamesWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Turning game uploads on and off: the setting, and the upload work it schedules or cancels. */
@RunWith(AndroidJUnit4::class)
class UploadGamesViewModelDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val work = WorkManager.getInstance(app)
    private lateinit var before: Settings

    @Before
    fun keep() {
        before = graph.settings.read()
        // With no server, the upload work ends at once instead of sending this device's games anywhere.
        graph.settings.update {
            it.copy(serverUrl = null, uploadGames = false, scopes = SignInScopes.of(uploadGames = true).toSet())
        }
    }

    @After
    fun restore() {
        UploadGamesWorker.cancel(app)
        graph.settings.write(before)
    }

    @Test
    fun uploadsTurnedOnAreScheduledAndOffAreCancelled() =
        runBlocking<Unit> {
            val model = UploadGamesViewModel(app)
            model.turn(true)
            withTimeout(WAIT_MS) { while (!graph.settings.read().uploadGames) delay(POLL_MS) }
            // The setting is written before the work is scheduled, so seeing it on doesn't mean the work is there yet.
            withTimeout(WAIT_MS) { while (uploads().none { it.state.isScheduled }) delay(POLL_MS) }
            model.turn(false)
            withTimeout(WAIT_MS) { while (graph.settings.read().uploadGames) delay(POLL_MS) }
            withTimeout(WAIT_MS) { while (uploads().any { !it.state.isFinished }) delay(POLL_MS) }
            assertTrue(uploads().all { it.state == WorkInfo.State.CANCELLED })
        }

    private fun uploads() = work.getWorkInfosForUniqueWork(UploadGamesWorker.NAME).get()

    private val WorkInfo.State.isScheduled get() = this == WorkInfo.State.ENQUEUED || this == WorkInfo.State.RUNNING

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 50L
    }
}
