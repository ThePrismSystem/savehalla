package io.github.theprismsystem.savehalla.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.status.PendingAnswers
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.ui.conflict.ConflictViewModel
import io.github.theprismsystem.savehalla.ui.games.WhichGameViewModel
import io.github.theprismsystem.savehalla.ui.versions.VersionsViewModel
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.test.assertNull

/** What answering a conflict or a which-game question stores, and the sync it starts. */
@RunWith(AndroidJUnit4::class)
class AnswerViewModelsDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val graph = SyncGraph.get(app)
    private val work = WorkManager.getInstance(app)
    private val pkg = "test.answers.${UUID.randomUUID().toString().take(ID_CHARS)}"
    private val game = "/storage/emulated/0/Games/${UUID.randomUUID()}.iso"
    private lateinit var records: SyncRecords
    private lateinit var answers: MatchAnswers
    private lateinit var pending: PendingAnswers

    @Before
    fun keep() {
        records = graph.records.read()
        answers = graph.answers.read()
        pending = graph.pending.read()
    }

    @After
    fun restore() {
        work.cancelAllWorkByTag(SyncEmulatorWorker.tag(pkg)).result.get()
        graph.records.write(records)
        graph.answers.write(answers)
        graph.pending.write(pending)
    }

    @Test
    fun aConflictsAnswerIsStoredAndItsEmulatorSyncs() =
        runBlocking<Unit> {
            // A state's conflict is kept under its game's path and slot.
            val conflict =
                Conflict(
                    game,
                    ROM,
                    pkg,
                    slot = 1,
                    statePath = "states/a.s01",
                    remoteId = 70,
                    remoteDevice = "dev-2",
                    remoteDeviceName = "Odin",
                )
            graph.records.update { it.copy(conflicts = it.conflicts + (conflict.key to conflict)) }
            val model = ConflictViewModel(app)
            model.open(conflict.key)
            assertEquals("Odin", withTimeout(WAIT_MS) { model.state.first { it != null } }?.rommDevice)
            model.answer(Choice.KEEP_ROMM)
            withTimeout(WAIT_MS) {
                while (graph.records
                        .read()
                        .answers[conflict.key]
                        ?.choice != Choice.KEEP_ROMM
                ) {
                    delay(POLL_MS)
                }
            }
            assertFalse(conflict.key in graph.records.read().conflicts)
            waitForSync()
        }

    @Test
    fun aPickedGameIsStoredAndItsEmulatorSyncs() =
        runBlocking<Unit> {
            answer(ROM)
            assertEquals(ROM, graph.answers.read().byPath[game])
        }

    @Test
    fun notInRommIsStoredAsNoGame() =
        runBlocking<Unit> {
            answer(null)
            // Kept as an answer of no game, so the question isn't asked again.
            assertEquals(
                true,
                graph.answers
                    .read()
                    .byPath
                    .containsKey(game),
            )
            assertNull(graph.answers.read().byPath[game])
        }

    private suspend fun answer(romId: Int?) {
        graph.pending.update { it.copy(byEmulator = it.byEmulator + (pkg to listOf(game))) }
        val model = WhichGameViewModel(app)
        model.open(game)
        model.answer(romId)
        withTimeout(WAIT_MS) {
            while (!graph.answers
                    .read()
                    .byPath
                    .containsKey(game)
            ) {
                delay(POLL_MS)
            }
        }
        // The question goes after the answer is stored.
        withTimeout(WAIT_MS) { while (graph.pending.read().emulatorOf(game) != null) delay(POLL_MS) }
        waitForSync()
    }

    /** The emulator's sync was queued, under the tag its runs carry. */
    private suspend fun waitForSync() {
        withTimeout(WAIT_MS) {
            while (work.getWorkInfosByTag(SyncEmulatorWorker.tag(pkg)).get().isEmpty()) delay(POLL_MS)
        }
    }

    @Test
    fun aClosedVersionsScreenStaysClosed() =
        runBlocking<Unit> {
            val model = VersionsViewModel(app)
            withContext(Dispatchers.Main) {
                model.open(game)
                model.close()
            }
            // The load that the close stopped.
            val loads = model.viewModelScope.coroutineContext.job.children
            withTimeout(WAIT_MS) { loads.forEach { it.join() } }
            assertNull(model.state.value)
            withContext(Dispatchers.Main) { model.open(game) }
            withTimeout(WAIT_MS) { model.state.first { it?.rows != null } }
        }

    private companion object {
        const val ROM = 12
        const val ID_CHARS = 8
        const val WAIT_MS = 10_000L
        const val POLL_MS = 50L
    }
}
