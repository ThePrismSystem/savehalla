package io.github.theprismsystem.savehalla.ui

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.ui.emulators.EmulatorsViewModel
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

/** What turning an emulator on starts. */
@RunWith(AndroidJUnit4::class)
class EmulatorsViewModelDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val work = WorkManager.getInstance(app)
    private val pkg = "test.watch.${UUID.randomUUID()}"
    private val queues = listOf(StartHelperWorker.NAME, "sync-$pkg")
    private lateinit var before: Settings

    @Before
    fun keep() {
        before = graph.settings.read()
        // The other tests share the helper, which these jobs could replace. A helper that is new to SaveHalla
        // would also have every emulator checked, turned on just now or not.
        queues.forEach(::hold)
    }

    @After
    fun restore() {
        queues.forEach { work.cancelUniqueWork(it).result.get() }
        graph.settings.write(before)
    }

    @Test
    fun anEmulatorTurnedOnSyncsStraightAway() =
        runBlocking<Unit> {
            graph.settings.update {
                it.copy(serverUrl = "http://127.0.0.1:9", deviceId = "watch", signedOut = false, backupStarted = true)
            }
            EmulatorsViewModel(app).watch(pkg, true)
            withTimeout(WAIT_MS) {
                while (work.getWorkInfosByTag(SyncEmulatorWorker.tag(pkg)).get().isEmpty()) delay(POLL_MS)
            }
        }

    /** Has the jobs queued under [name] from now on wait, so none runs. */
    private fun hold(name: String) {
        val never = OneTimeWorkRequestBuilder<StartHelperWorker>().setInitialDelay(1, TimeUnit.DAYS).build()
        work.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, never).result.get()
    }

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 50L
    }
}
