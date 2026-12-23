package io.github.theprismsystem.savehalla.ui.settings

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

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

    private companion object {
        // Longer than the model's ten-second tick.
        const val WAIT_MS = 15_000L
    }
}
