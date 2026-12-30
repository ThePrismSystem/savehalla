package io.github.theprismsystem.savehalla.core.launch

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Answer
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LaunchAnswerTest {
    private val dir: File = Files.createTempDirectory("answer").toFile()
    private val records = JsonFileStore(File(dir, "records.json"), SyncRecords.serializer()) { SyncRecords() }
    private val answer = LaunchAnswer(records, PKG)
    private val kirby = LaunchOffer(gshe, save(70, 1), conflict = false)
    private val zelda = LaunchOffer(gale, save(71, 2), conflict = true)
    private val offer = LaunchDecision.Offer(listOf(kirby, zelda))

    private fun save(
        id: Int,
        romId: Int,
    ) = RommSave(
        id,
        "save.zip",
        "autosave",
        "2026-12-23T10:00:00",
        "theirs",
        romId,
        "dolphin_standalone",
        "dev-2",
        "Odin",
    )

    private fun conflictOf(game: LaunchOffer) =
        records.read().conflicts[ConflictKey(GameKey(PKG, game.target.game.path))]

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun popupDeadlineLeavesTimeForThePull() {
        // Held at 1 s, asked at 6 s: the hold ends at 61 s, and the pull keeps its 15 s.
        assertEquals(40_000, LaunchAnswer.answerWindowMs(heldAtMs = 1_000, nowMs = 6_000))
        assertEquals(0, LaunchAnswer.answerWindowMs(heldAtMs = 1_000, nowMs = 50_000))
    }

    @Test
    fun writesStopBeforeTheHoldEnds() {
        // Held at 1 s, the helper lets the emulator run at 61 s, whether or not this session hears
        // of it. A restore that starts must have 5 s to finish first.
        assertTrue(LaunchAnswer.mayWrite(heldAtMs = 1_000, nowMs = 55_999))
        assertFalse(LaunchAnswer.mayWrite(heldAtMs = 1_000, nowMs = 56_000))
    }

    @Test
    fun releaseDuringThePullStopsBeforeWriting() {
        var released = false
        val pulled = mutableListOf<LaunchOffer>()
        val outcomes =
            runBlocking {
                answer.act(Choice.KEEP_ROMM, offer, { released }) { game ->
                    pulled += game
                    // The helper lets the emulator run while this pull is under way.
                    released = true
                    PullOutcome.Pulled
                }
            }
        assertEquals(listOf(kirby), pulled)
        assertEquals(listOf(kirby to PullOutcome.Pulled, zelda to PullOutcome.Conflict), outcomes)
        assertNull(conflictOf(kirby))
        assertEquals(71, conflictOf(zelda)?.remoteId)
    }

    @Test
    fun pullsThatDidntComeDownWaitAsConflicts() {
        val failed = PullOutcome.Failed("no space")
        val outcomes =
            runBlocking {
                answer.act(Choice.KEEP_ROMM, offer, { false }) { game ->
                    if (game == kirby) PullOutcome.SignedOut else failed
                }
            }
        assertEquals(listOf(kirby to PullOutcome.SignedOut, zelda to failed), outcomes)
        assertEquals(70, conflictOf(kirby)?.remoteId)
        assertEquals("dev-2", conflictOf(zelda)?.remoteDevice)
        assertEquals("Odin", conflictOf(zelda)?.remoteDeviceName)
    }

    @Test
    fun bKeepsThisDevicesSaveOnlyWhereItChanged() {
        assertEquals(
            emptyList(),
            runBlocking {
                answer.act(Choice.KEEP_DEVICE, offer, { false }) { error("no pull") }
            },
        )
        // Kirby didn't change here, so its older save must not go up over RomM's. The answer for
        // Zelda stands for RomM's save as offered, so a newer one is asked about again.
        assertEquals(
            mapOf(
                ConflictKey(GameKey(PKG, gale.game.path)) to
                    Answer(Choice.KEEP_DEVICE, zelda.local, zelda.remote.id, zelda.remote.updatedAt),
            ),
            records.read().answers,
        )
    }

    @Test
    fun bTakesAnEarlierQuestionItAnswersOffTheList() {
        answer.leave(offer)
        assertEquals(70, conflictOf(kirby)?.remoteId)
        runBlocking { answer.act(Choice.KEEP_DEVICE, offer, { false }) { error("no pull") } }
        assertEquals(setOf(ConflictKey(GameKey(PKG, gshe.game.path))), records.read().conflicts.keys)
    }

    @Test
    fun unansweredOffersWaitAsConflicts() {
        // No answer in time, or no popup because the overlay isn't allowed.
        val here = mapOf("a.gci" to FileEntry("a.gci", false, 8, 2), "b.gci" to FileEntry("b.gci", false, 8, 3))
        val changedHere = LaunchDecision.Offer(listOf(kirby.copy(local = here), zelda))
        runBlocking { answer.act(null, changedHere, { false }) { error("no pull") } }
        assertEquals(3L, conflictOf(kirby)?.localChangedAtMs)
        assertEquals(here, conflictOf(kirby)?.local)
        assertEquals(71, conflictOf(zelda)?.remoteId)
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
    }
}
