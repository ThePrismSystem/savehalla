package io.github.theprismsystem.savehalla.ui

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.SameSaves
import io.github.theprismsystem.savehalla.core.status.RowKind
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.ui.share.UseUiState
import io.github.theprismsystem.savehalla.ui.share.UseViewModel
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val DUCK = "com.github.stenzek.duckstation"

/** ARMSX1, which can use DuckStation's saves. Neither is on the test device. */
private const val ARMS = "com.nanodata.armsx"

@RunWith(AndroidJUnit4::class)
class UseViewModelDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val game = LocalGame("/storage/emulated/0/Games/${UUID.randomUUID()}.chd", 1, 1, "psx", null, null)
    private val row = StatusRow(game.path, DUCK, "Game", "DuckStation", RowKind.entries.first(), null, null)
    private lateinit var settings: Settings
    private lateinit var library: LibraryIndex

    @Before
    fun keep() {
        settings = graph.settings.read()
        library = graph.library.read()
        graph.settings.update {
            it.copy(
                serverUrl = "http://127.0.0.1:1",
                deviceId = "dev-1",
                signedOut = false,
                backupStarted = true,
                watched = setOf(DUCK, ARMS),
                sameSaves = SameSaves(),
            )
        }
        graph.library.write(LibraryIndex(listOf(game)))
    }

    @After
    fun restore() {
        listOf(DUCK, ARMS).forEach {
            WorkManager
                .getInstance(app)
                .cancelAllWorkByTag(SyncEmulatorWorker.tag(it))
                .result
                .get()
        }
        graph.settings.write(settings)
        graph.library.write(library)
    }

    private fun onMain(what: () -> Unit) = instrumentation.runOnMainSync(what)

    private fun UseViewModel.await(what: (UseUiState) -> Boolean): UseUiState =
        runBlocking { withTimeout(WAIT_MS) { checkNotNull(state.first { it != null && what(it) }) } }

    @Test
    fun aCopyThatCannotBeMadeSaysSoOnItsRow() {
        val model = UseViewModel(app)
        onMain { model.open(row) }
        val shown = model.await { true }
        assertEquals(listOf(ARMS), shown.rows.map { it.pkg })
        assertFalse(shown.same)
        onMain { model.copy(listOf(ARMS)) }
        val outcome =
            assertNotNull(
                model
                    .await { !it.working && it.rows.single().outcome != null }
                    .rows
                    .single()
                    .outcome,
            )
        assertNotEquals<CopyOutcome>(CopyOutcome.Copied, outcome)
        onMain { model.close() }
        assertNull(model.state.value)
    }

    @Test
    fun keepingAGamesSavesTheSameCanBeTurnedOff() {
        graph.settings.update { it.copy(sameSaves = SameSaves(all = true)) }
        val model = UseViewModel(app)
        onMain { model.open(row) }
        model.await { it.same }
        onMain { model.keepSame(false) {} }
        model.await { !it.same && !it.working }
        assertFalse(
            graph.settings
                .read()
                .sameSaves
                .keeps(game.path),
        )
    }

    private companion object {
        const val WAIT_MS = 30_000L
    }
}
