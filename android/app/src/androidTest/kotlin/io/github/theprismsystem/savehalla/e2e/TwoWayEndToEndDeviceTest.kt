package io.github.theprismsystem.savehalla.e2e

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.theprismsystem.savehalla.MainActivity
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.shell
import io.github.theprismsystem.savehalla.ui.conflict.ConflictViewModel
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Two-way sync with the RomM test server: RomM's newer save at launch, conflicts, and a pulled state. */
@RunWith(AndroidJUnit4::class)
class TwoWayEndToEndDeviceTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val e2e = EndToEnd(rule)

    @After
    fun cleanUp() = e2e.cleanUp()

    @Test
    fun twoWayOffersRommsNewerSaveAtLaunch() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = start()
            val romId = romm.romId(DISC)

            // The first start finds nothing newer in RomM, and closing it uploads to the shared slot.
            val before = e2e.playOnce()
            await("the save in RomM's shared slot") { e2e.autosaves(romm, romId).isNotEmpty() }
            e2e.awaitWork()

            // Another device saves later.
            val newer = e2e.gci("newer, from Odin".toByteArray())
            val newerId =
                romm.uploadSave(
                    romId,
                    "autosave",
                    romm.registerDevice("Odin"),
                    SAVE_NAME to newer,
                    "e2e-newer",
                )

            e2e.startStandIn()
            e2e.await("the launch popup to have focus") { e2e.popupHasFocus() }
            // The popup takes no answer in its first moments, so press until it does.
            e2e.await("the stand-in to load its save") {
                if (e2e.popupHasFocus()) shell("input gamepad keyevent KEYCODE_BUTTON_A")
                e2e.read(LOADED) != null
            }
            assertContentEquals(data(newer), e2e.read(LOADED)?.let(::data))
            assertEquals(listOf(before.toList()), e2e.safetyCopies().map { it.readBytes().toList() })

            // The stand-in writes over RomM's save as it runs. Closing it sends that to the shared
            // slot.
            e2e.await(
                "the stand-in's own save",
            ) { e2e.read(SAVE)?.let { !data(it).contentEquals(data(newer)) } ?: false }
            e2e.closeStandIn()
            await("the stand-in's change in RomM") {
                e2e.autosaves(romm, romId).any { it.getInt("id") > newerId }
            }
            e2e.awaitWork()
            assertEquals(
                emptyMap(),
                e2e.graph.records
                    .read()
                    .conflicts,
            )
            nextStartAsksNothing(romm, romId)
        }
    }

    @Test
    fun aDownloadEndsWhatIsLeftOfTheEmulator() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = start()
            val romId = romm.romId(DISC)
            val played = e2e.playAndLeave()
            await("the save in RomM") {
                e2e.autosaves(romm, romId).any { data(romm.content(it.getInt("id"))).contentEquals(data(played)) }
            }
            e2e.awaitWork()
            val newer = e2e.gci("newer, from Odin".toByteArray())
            romm.uploadSave(romId, "autosave", romm.registerDevice("Odin"), SAVE_NAME to newer, "e2e-left")
            SyncEmulatorWorker.enqueue(e2e.app, STAND_IN_PACKAGE, check = true)
            await("RomM's newer save") {
                e2e.read(SAVE)?.let(::data)?.contentEquals(data(newer)) == true
            }
            assertFalse(e2e.isLeft(), "the download left the process")
        }
    }

    @Test
    fun aConflictIsSettledEitherWay() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = start()
            val romId = romm.romId(DISC)
            e2e.playOnce()
            await("the save in RomM's shared slot") { e2e.autosaves(romm, romId).isNotEmpty() }
            e2e.awaitWork()
            val odin = romm.registerDevice("Odin")

            // Keep RomM's: Odin's save goes on the card, and a safety copy keeps this device's.
            val (local, odins) = conflict(romm, romId, odin, "keep RomM's")
            answer(Choice.KEEP_ROMM)
            await("Odin's save on the card") {
                e2e.read(SAVE)?.let { data(it).contentEquals(data(odins)) } == true
            }
            e2e.awaitWork()
            assertTrue(e2e.safetyCopies().any { it.readBytes().contentEquals(local) })
            assertEquals(
                emptyMap(),
                e2e.graph.records
                    .read()
                    .conflicts,
            )

            // Keep this device's: it goes to RomM over Odin's newer save.
            val (kept, _) = conflict(romm, romId, odin, "keep this device's")
            answer(Choice.KEEP_DEVICE)
            await("this device's save as RomM's newest") {
                val newest =
                    e2e
                        .autosaves(
                            romm,
                            romId,
                        ).maxWith(compareBy({ it.getString("updated_at") }, { it.getInt("id") }))
                data(romm.content(newest.getInt("id"))).contentEquals(data(kept))
            }
            e2e.awaitWork()
            assertEquals(
                emptyMap(),
                e2e.graph.records
                    .read()
                    .conflicts,
            )
        }
    }

    @Test
    fun aStateInRommReachesTheEmulator() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val romm = start()
            val romId = romm.romId(DISC)
            // Another device's state, in a slot this device hasn't used.
            val state = "slot 2, from Odin".toByteArray() + ByteArray(STATE_PADDING)
            romm.uploadState(romId, romm.registerDevice("Odin"), PULLED_STATE to state)

            e2e.playOnce()
            await("Odin's state in the stand-in's folder") {
                e2e.read("$FILES/StateSaves/$PULLED_STATE")?.contentEquals(state) == true
            }
            val (save, own) = e2e.uploaded(romm, romId, "autosave")
            e2e.assertRommHolds(romm, save, own)
        }
    }

    /** Sets up two-way sync and lets the first sync end, which could upload the save that a test expects from a close. */
    private fun start(): RommAdmin {
        val romm = e2e.admin()
        e2e.startSyncing(romm, SyncMode.TWO_WAY)
        e2e.awaitWork()
        return romm
    }

    private fun await(
        what: String,
        condition: () -> Boolean,
    ) = e2e.await(what, UPLOAD_TIMEOUT_MS, e2e::known, condition)

    /** RomM's newest save is this device's own, so a start asks nothing and keeps no copy. */
    private fun nextStartAsksNothing(
        romm: RommAdmin,
        romId: Int,
    ) {
        val copies = e2e.safetyCopies().size
        val newest = e2e.autosaves(romm, romId).maxOf { it.getInt("id") }
        // The stand-in only writes once SaveHalla lets it start, and the popup would hold it.
        e2e.playOnce(check = { assertFalse("the launch popup took focus", e2e.popupHasFocus()) })
        await("the next save in RomM") {
            e2e.autosaves(romm, romId).any {
                it.getInt("id") >
                    newest
            }
        }
        e2e.awaitWork()
        assertEquals(copies, e2e.safetyCopies().size)
        assertEquals(
            emptyMap(),
            e2e.graph.records
                .read()
                .conflicts,
        )
    }

    /**
     * Plays while Odin saves a newer save, then closes the stand-in, which leaves a conflict.
     * Returns this device's save and Odin's.
     */
    private fun conflict(
        romm: RommAdmin,
        romId: Int,
        odin: String,
        label: String,
    ): Pair<ByteArray, ByteArray> {
        val odins = e2e.gci("from Odin, $label".toByteArray())
        val hash = "e2e-${label.hashCode()}"
        val local = e2e.playOnce(beforeClose = { romm.uploadSave(romId, "autosave", odin, SAVE_NAME to odins, hash) })
        val saveConflict = {
            e2e.graph.records
                .read()
                .conflicts.values
                .any { it.slot == null }
        }
        await("the conflict", saveConflict)
        // An answer to a question that its sync can still change would not count.
        e2e.awaitWork()
        return local to odins
    }

    private fun answer(choice: Choice) {
        val conflict =
            e2e.graph.records
                .read()
                .conflicts.values
                .single { it.slot == null }
        ConflictViewModel(e2e.app).apply {
            open(conflict.key)
            // An answer counts only for the question on the screen.
            runBlocking { withTimeout(QUESTION_MS) { state.first { it != null } } }
            answer(choice)
        }
        // Taking the answer removes the question. One that came too late would leave it.
        await("the answer to be taken") {
            conflict.key !in
                e2e.graph.records
                    .read()
                    .conflicts
        }
    }

    private companion object {
        const val PULLED_STATE = "GSHE01.s02"
        const val STATE_PADDING = 4096
        const val QUESTION_MS = 10_000L
    }
}
