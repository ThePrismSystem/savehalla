package io.github.theprismsystem.savehalla.ui

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.start.running
import io.github.theprismsystem.savehalla.ui.status.StatusViewModel
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class StatusViewModelDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = ViewModelStore()

    @After
    fun cleanUp() {
        instrumentation.runOnMainSync { store.clear() }
        scope.cancel()
    }

    @Test
    fun runningHelperIsFoundWhenStatusOpens() {
        assertNotNull(runBlocking { graph.launcher(scope).running() }, "the device run starts the helper")
        // As after a cold start, with no status service connected and no sync run yet.
        graph.helperRunning.value = false
        lateinit var model: StatusViewModel
        instrumentation.runOnMainSync {
            model =
                ViewModelProvider(
                    store,
                    ViewModelProvider.AndroidViewModelFactory.getInstance(app),
                )[StatusViewModel::class.java]
        }
        scope.launch { model.state.collect {} }
        awaitHelper()
        // It asks again for as long as the screen shows, as nothing else may say what became of the helper.
        graph.helperRunning.value = false
        awaitHelper()
    }

    private fun awaitHelper() {
        val deadline = System.currentTimeMillis() + WAIT_MS
        while (!graph.helperRunning.value && System.currentTimeMillis() < deadline) Thread.sleep(POLL_MS)
        assertTrue(graph.helperRunning.value, "Status still says the helper isn't running")
    }

    private companion object {
        const val WAIT_MS = 20_000L
        const val POLL_MS = 50L
    }
}
