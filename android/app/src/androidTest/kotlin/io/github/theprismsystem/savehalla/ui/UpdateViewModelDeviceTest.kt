package io.github.theprismsystem.savehalla.ui

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.update.UpdateState
import io.github.theprismsystem.savehalla.core.update.WhatsNew
import io.github.theprismsystem.savehalla.ui.update.UpdateUi
import io.github.theprismsystem.savehalla.ui.update.UpdateViewModel
import io.github.theprismsystem.savehalla.ui.update.updateRelease
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class UpdateViewModelDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val store = graph.updates.store
    private val next = updateRelease("99.0.0", Long.MAX_VALUE)
    private lateinit var settings: Settings
    private lateinit var updates: UpdateState

    @Before
    fun keep() {
        settings = graph.settings.read()
        updates = store.read()
    }

    @After
    fun restore() {
        graph.settings.write(settings)
        store.write(updates)
    }

    private fun UpdateViewModel.await(what: (UpdateUi) -> Boolean): UpdateUi =
        runBlocking { withTimeout(WAIT_MS) { checkNotNull(state.first { it != null && what(it) }) } }

    @Test
    fun theChangelogOpensOnlyForANewVersion() {
        store.write(UpdateState(newer = listOf(next)))
        val model = UpdateViewModel(app)
        model.open()
        assertEquals(next, model.await { it.open }.newest)
        model.later()
        model.await { !it.open }

        store.write(UpdateState())
        val none = UpdateViewModel(app)
        none.open()
        assertNull(none.await { !it.open }.newest)
    }

    @Test
    fun whatIsNewIsGoneOnceItWasSeen() {
        val news = WhatsNew("0.1.0", listOf(next), 1)
        store.write(UpdateState(whatsNew = news))
        val model = UpdateViewModel(app)
        assertEquals(news, model.await { it.whatsNew != null }.whatsNew)
        model.closeWhatsNew()
        model.await { it.whatsNew == null }
        assertNull(store.read().whatsNew)
    }

    @Test
    fun turningAutomaticUpdatesOffIsStored() {
        graph.settings.update { it.copy(autoUpdate = true) }
        val model = UpdateViewModel(app)
        model.await { it.auto }
        model.auto(false)
        model.await { !it.auto }
        assertEquals(false, graph.settings.read().autoUpdate)
    }

    private companion object {
        const val WAIT_MS = 15_000L
    }
}
