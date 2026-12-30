package io.github.theprismsystem.savehalla.ui

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

/** What turning an emulator on starts. */
@RunWith(AndroidJUnit4::class)
class EmulatorsViewModelDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val work = WorkManager.getInstance(app)
    private val pkg = "test.watch.${UUID.randomUUID()}"
    private lateinit var before: Settings

    @Before
    fun keep() {
        before = graph.settings.read()
    }

    @After
    fun restore() {
        work.cancelAllWorkByTag(SyncEmulatorWorker.tag(pkg)).result.get()
        graph.settings.write(before)
    }

    @Test
    fun anEmulatorTurnedOnSyncsStraightAway() =
        runBlocking<Unit> {
            graph.settings.update {
                it.copy(serverUrl = "http://127.0.0.1:9", deviceId = "watch", signedOut = false, backupStarted = true)
            }
            // A helper that SaveHalla hears of for the first time has every emulator checked. This one it knows.
            val earlier = helperWork().map { it.id }
            StartHelperWorker.enqueue(app)
            withTimeout(WAIT_MS) {
                while (helperWork().none { it.id !in earlier && it.state.isFinished }) delay(POLL_MS)
            }
            EmulatorsViewModel(app).watch(pkg, true)
            withTimeout(WAIT_MS) {
                while (work.getWorkInfosByTag(SyncEmulatorWorker.tag(pkg)).get().isEmpty()) delay(POLL_MS)
            }
        }

    private fun helperWork() = work.getWorkInfosForUniqueWork(StartHelperWorker.NAME).get()

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 50L
    }
}
