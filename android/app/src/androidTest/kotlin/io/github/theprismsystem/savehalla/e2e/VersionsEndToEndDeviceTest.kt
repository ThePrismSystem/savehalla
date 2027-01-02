package io.github.theprismsystem.savehalla.e2e

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.shell
import io.github.theprismsystem.savehalla.ui.status.OlderSave
import io.github.theprismsystem.savehalla.ui.versions.VersionsMessage
import io.github.theprismsystem.savehalla.ui.versions.VersionsViewModel
import io.github.theprismsystem.savehalla.work.lockKeys
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** A restore from the Versions screen waits its turn, and never writes a running emulator's save. */
@RunWith(AndroidJUnit4::class)
class VersionsEndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val e2e = EndToEnd(rule)

    @After
    fun cleanUp() = e2e.cleanUp()

    @Test
    fun aRestoreLeavesARunningEmulatorAndASyncAlone() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            val slot = e2e.slot()
            val first = e2e.playOnce()
            val version = e2e.uploaded(romm, romm.romId(DISC), slot).first.getInt("id")

            // The stand-in stays open with a newer save.
            e2e.startStandIn()
            e2e.await("the stand-in's next save") { e2e.read(SAVE)?.contentEquals(first) == false }
            val open = VersionsViewModel(e2e.app)
            rule.runOnUiThread { open.open(File(e2e.folder, DISC).path) }
            e2e.await("the version in the list") {
                open.state.value
                    ?.rows
                    .orEmpty()
                    .any { it.id == version }
            }
            val row = checkNotNull(open.state.value?.rows).single { it.id == version }
            val asked = OlderSave.InRomm(row)
            val playing = e2e.read(SAVE)
            rule.runOnUiThread { open.restore(asked) }
            e2e.await("the restore to be refused") { open.state.value?.message is VersionsMessage.Running }
            assertContentEquals(playing, e2e.read(SAVE))
            assertEquals(emptyList(), e2e.safetyCopies())

            // Closed, but another run has the emulator's saves, as a sync would.
            val done = CompletableDeferred<Unit>()
            val held = CompletableDeferred<Unit>()
            e2e.graph.scope.launch {
                e2e.graph.locks.alone(e2e.graph.lockKeys(STAND_IN_PACKAGE)) {
                    held.complete(Unit)
                    done.await()
                }
            }
            try {
                runBlocking { held.await() }
                e2e.closeStandIn()
                e2e.await("the stand-in to stop") { shell("pidof $STAND_IN_PACKAGE").isBlank() }
                rule.runOnUiThread { open.restore(asked) }
                Thread.sleep(LOCKED_MS)
                assertIs<VersionsMessage.Working>(open.state.value?.message)
                assertContentEquals(playing, e2e.read(SAVE))
            } finally {
                done.complete(Unit)
            }
            e2e.await("the restore") { open.state.value?.message is VersionsMessage.Restored }
            assertContentEquals(data(first), e2e.read(SAVE)?.let(::data))
        }
    }

    /** What is left of a closed emulator could go on with the save it read, so a restore ends it first. */
    @Test
    fun aRestoreEndsWhatIsLeftOfTheEmulator() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = e2e.admin()
            e2e.startSyncing(romm, SyncMode.BACKUP_ONLY)
            val first = e2e.playOnce()
            val version = e2e.uploaded(romm, romm.romId(DISC), e2e.slot()).first.getInt("id")
            e2e.playAndLeave()
            val open = VersionsViewModel(e2e.app)
            rule.runOnUiThread { open.open(File(e2e.folder, DISC).path) }
            e2e.await("the version in the list") {
                open.state.value
                    ?.rows
                    .orEmpty()
                    .any { it.id == version }
            }
            val row = checkNotNull(open.state.value?.rows).single { it.id == version }
            rule.runOnUiThread { open.restore(OlderSave.InRomm(row)) }
            e2e.await("the restore") { open.state.value?.message is VersionsMessage.Restored }
            assertFalse(e2e.isLeft(), "the restore left the process")
            assertContentEquals(data(first), e2e.read(SAVE)?.let(::data))
        }
    }

    private companion object {
        /** Longer than a restore takes. */
        const val LOCKED_MS = 3_000L
    }
}
