package io.github.theprismsystem.savehalla.e2e

import android.content.Context
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.R
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.share.CopyOutcome
import io.github.theprismsystem.savehalla.core.share.SameSaves
import io.github.theprismsystem.savehalla.shell
import io.github.theprismsystem.savehalla.work.ShareSavesWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val SECOND_MS = 1000

/** Saves that go from the stand-in to a second emulator on the device, through the real helper and sigil. */
@RunWith(AndroidJUnit4::class)
class SameSavesEndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val e2e = EndToEnd(rule)
    private val save = "GC/USA/Card A/$SAVE_NAME"

    @After
    fun cleanUp() = e2e.cleanUp()

    private fun second(): ByteArray? = e2e.read("$SECOND_FILES/$save", SECOND_PACKAGE)

    private fun start(
        mode: SyncMode,
        same: Boolean,
    ) {
        e2e.startSyncing(e2e.admin(), mode)
        shell("mkdir -p $SECOND_FILES/GC/USA")
        e2e.graph.settings.update {
            it.copy(watched = setOf(STAND_IN_PACKAGE, SECOND_PACKAGE), sameSaves = SameSaves(all = same))
        }
    }

    /** What SaveHalla knows of the shared saves, for a failure's message. */
    private fun known() = "${e2e.graph.shared.read()} ${e2e.graph.records.read().games}"

    /** Waits until no sync and no copy between the emulators runs or is to run. */
    private fun awaitWork() =
        e2e.await("the syncs and copies", UPLOAD_TIMEOUT_MS, ::known) {
            val work = WorkManager.getInstance(ApplicationProvider.getApplicationContext())
            listOf(SyncEmulatorWorker::class, ShareSavesWorker::class)
                .flatMap { work.getWorkInfosByTag(it.java.name).get() }
                .all { it.state.isFinished }
        }

    private fun newestInRomm() = data(e2e.admin().content(rommSaves().maxOf { it.getInt("id") }))

    private fun rommSaves() = e2e.admin().let { it.saves(it.romId(DISC)) }

    @Test
    fun aCloseGivesTheSaveToTheOtherEmulator() {
        ActivityScenario.launch(MainActivity::class.java).use {
            start(SyncMode.BACKUP_ONLY, same = true)
            repeat(2) { round ->
                val played = e2e.playOnce()
                e2e.await("save $round in the second emulator", UPLOAD_TIMEOUT_MS, ::known) {
                    second()?.let(::data)?.contentEquals(data(played)) == true
                }
                e2e.await("save $round in RomM", UPLOAD_TIMEOUT_MS) {
                    val romm = e2e.admin()
                    val saves = romm.saves(romm.romId(DISC))
                    saves.size == round + 1 &&
                        saves.any { data(romm.content(it.getInt("id"))).contentEquals(data(played)) }
                }
            }
            // The copy in the second emulator doesn't go up as well.
            awaitWork()
            assertEquals(2, rommSaves().size)
        }
    }

    @Test
    fun aSaveIsCopiedOnce() {
        ActivityScenario.launch(MainActivity::class.java).use {
            start(SyncMode.TWO_WAY, same = false)
            val played = e2e.playOnce()
            e2e.await("the save in RomM", UPLOAD_TIMEOUT_MS) { rommSaves().isNotEmpty() }
            val copied =
                runBlocking {
                    e2e.graph.shares.copy(File(e2e.folder, DISC).path, STAND_IN_PACKAGE, listOf(SECOND_PACKAGE))
                }
            assertEquals(mapOf<String, CopyOutcome>(SECOND_PACKAGE to CopyOutcome.Copied), copied)
            assertContentEquals(data(played), second()?.let(::data))
        }
    }

    @Test
    fun aCopyEndsWhatIsLeftOfTheEmulator() {
        ActivityScenario.launch(MainActivity::class.java).use {
            start(SyncMode.TWO_WAY, same = false)
            val played = e2e.playOnce()
            e2e.await("the save in RomM", UPLOAD_TIMEOUT_MS) { rommSaves().isNotEmpty() }
            val path = File(e2e.folder, DISC).path
            runBlocking { e2e.graph.shares.copy(path, STAND_IN_PACKAGE, listOf(SECOND_PACKAGE)) }
            e2e.playAndLeave()
            val back = runBlocking { e2e.graph.shares.copy(path, SECOND_PACKAGE, listOf(STAND_IN_PACKAGE)) }
            assertEquals(mapOf<String, CopyOutcome>(STAND_IN_PACKAGE to CopyOutcome.Copied), back)
            assertFalse(e2e.isLeft(), "the copy left the process")
            assertContentEquals(data(played), e2e.read(SAVE)?.let(::data))
        }
    }

    @Test
    fun differentSavesWaitForTheAnswer() {
        ActivityScenario.launch(MainActivity::class.java).use {
            start(SyncMode.TWO_WAY, same = false)
            val older = e2e.playOnce()
            e2e.await("the first save in RomM", UPLOAD_TIMEOUT_MS) { rommSaves().isNotEmpty() }
            runBlocking {
                e2e.graph.shares.copy(File(e2e.folder, DISC).path, STAND_IN_PACKAGE, listOf(SECOND_PACKAGE))
            }
            // File times are whole seconds, so the copy and the next save could look equally old.
            val copiedAt = System.currentTimeMillis() / SECOND_MS
            e2e.await("the next second") { System.currentTimeMillis() / SECOND_MS > copiedAt }
            val newer = e2e.playOnce()
            e2e.graph.settings.update { it.copy(sameSaves = SameSaves(all = true)) }
            runBlocking { e2e.graph.shares.run() }
            e2e.await("the newer save in RomM", UPLOAD_TIMEOUT_MS) { rommSaves().size == 2 }
            assertEquals(
                emptyMap(),
                e2e.graph.records
                    .read()
                    .conflicts,
            )
            assertContentEquals(data(older), second()?.let(::data))

            val answer = hasText(e2e.text(R.string.action_answer)) and hasClickAction()
            e2e.await("the question") { e2e.exists(answer) }
            e2e.click(answer)
            // The save of the stand-in, played last, is chosen.
            val use = hasText(e2e.text(R.string.saves_use)) and hasClickAction()
            e2e.await("the choice") { e2e.exists(use) }
            e2e.click(use)
            e2e.await("the chosen save in the second emulator", UPLOAD_TIMEOUT_MS, ::known) {
                second()?.let(::data)?.contentEquals(data(newer)) == true
            }
        }
    }

    @Test
    fun theOlderSaveStaysOnceItIsChosen() = theOlderSaveStays(SyncMode.TWO_WAY)

    @Test
    fun theOlderSaveStaysInBackUpOnlyToo() = theOlderSaveStays(SyncMode.BACKUP_ONLY)

    private fun theOlderSaveStays(mode: SyncMode) {
        ActivityScenario.launch(MainActivity::class.java).use {
            start(mode, same = false)
            val shares = e2e.graph.shares
            val context = ApplicationProvider.getApplicationContext<Context>()
            val path = File(e2e.folder, DISC).path
            val older = e2e.playOnce()
            e2e.await("the first save in RomM", UPLOAD_TIMEOUT_MS) { rommSaves().isNotEmpty() }
            runBlocking { shares.copy(path, STAND_IN_PACKAGE, listOf(SECOND_PACKAGE)) }
            val newer = e2e.playOnce()
            e2e.await("the newer save in RomM", UPLOAD_TIMEOUT_MS) { newestInRomm().contentEquals(data(newer)) }
            e2e.graph.settings.update { it.copy(sameSaves = SameSaves(all = true)) }
            runBlocking { shares.run() }

            val question =
                e2e.graph.shared
                    .read()
                    .questions
                    .getValue(path)
            val hashes = question.choices.mapValues { it.value.hash }
            shares.answer(path, SECOND_PACKAGE, hashes.getValue(SECOND_PACKAGE), hashes.values.toSet())
            runBlocking { shares.run() }
            e2e.await("the older save as RomM's newest", UPLOAD_TIMEOUT_MS, ::known) {
                newestInRomm().contentEquals(data(older))
            }
            // Neither emulator's next sync takes the other save back.
            listOf(STAND_IN_PACKAGE, SECOND_PACKAGE).forEach { SyncEmulatorWorker.enqueue(context, it) }
            awaitWork()
            assertContentEquals(data(older), data(checkNotNull(e2e.read(SAVE))))
            assertContentEquals(data(older), second()?.let(::data))
            assertEquals(
                emptyMap(),
                e2e.graph.records
                    .read()
                    .conflicts,
            )
        }
    }
}
