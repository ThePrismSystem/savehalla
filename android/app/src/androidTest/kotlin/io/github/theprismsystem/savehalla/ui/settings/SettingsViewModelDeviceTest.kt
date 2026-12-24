package io.github.theprismsystem.savehalla.ui.settings

import android.app.Application
import android.os.StrictMode
import android.os.StrictMode.ThreadPolicy
import android.os.strictmode.Violation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
class SettingsViewModelDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private lateinit var before: Settings

    @Before
    fun keep() {
        before = graph.settings.read()
    }

    @After
    fun restore() {
        graph.settings.write(before)
    }

    @Test
    fun theHeaderShowsAModeChosenElsewhere() =
        runBlocking<Unit> {
            graph.settings.update { it.copy(mode = SyncMode.TWO_WAY) }
            val model = SettingsViewModel(app)
            withTimeout(WAIT_MS) { model.syncMode.first { it == SyncMode.TWO_WAY } }

            // Setup writes the mode itself while this model already exists.
            graph.settings.update { it.copy(mode = SyncMode.BACKUP_ONLY) }

            withTimeout(WAIT_MS) { model.syncMode.first { it == SyncMode.BACKUP_ONLY } }
        }

    @Test
    fun settingChangesWriteOffTheMainThread() =
        runBlocking<Unit> {
            val keep = Settings.KEEP_CHOICES.filterNotNull().first { it != before.keepVersions }
            val writes = CopyOnWriteArrayList<Violation>()
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            lateinit var model: SettingsViewModel
            lateinit var usual: ThreadPolicy
            instrumentation.runOnMainSync {
                model = SettingsViewModel(app)
                usual = StrictMode.getThreadPolicy()
                StrictMode.setThreadPolicy(
                    ThreadPolicy
                        .Builder()
                        .detectDiskWrites()
                        .penaltyListener(Executors.newSingleThreadExecutor()) { writes += it }
                        .build(),
                )
            }
            try {
                instrumentation.runOnMainSync { model.keepVersions(keep) }
                withTimeout(WAIT_MS) { while (graph.settings.read().keepVersions != keep) delay(POLL_MS) }
                // StrictMode reports a main-thread write once the thread is idle again.
                instrumentation.waitForIdleSync()
                delay(REPORT_MS)
            } finally {
                instrumentation.runOnMainSync { StrictMode.setThreadPolicy(usual) }
            }
            // A write on the main thread can stall the screen on a slow card.
            assertEquals(emptyList(), writes.map { it.javaClass.simpleName })
        }

    private companion object {
        // Longer than the model's ten-second tick.
        const val WAIT_MS = 15_000L
        const val POLL_MS = 50L
        const val REPORT_MS = 1_000L
    }
}
