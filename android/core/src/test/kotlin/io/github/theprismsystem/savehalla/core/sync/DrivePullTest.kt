package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.FakeImage
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A pull for X1 BOX, whose drive has the saves of every game. The copy before it is only of the game's own. */
class DrivePullTest : PullRunnerFixture() {
    private val halo = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)
    private val target = GameTarget(LocalGame("/a.iso", 1, 1, "xbox", halo, null), 1, "/a.iso")
    private val drive = File(root, "hdd.img").apply { writeText("8 GB") }
    private val image = FakeImage()
    private val safety = safetyIn(safetyDir) { NOW }
    private val puller =
        PullRunner(
            source,
            image,
            records,
            { settings },
            PullEnvironment(safety, { NOW }, tempDir, drives = DriveSaves(image, image)),
        )
    private val definition = DefinitionLoader.loadAll().single { it.id == "x1-box" }
    private var closed = true
    private val over =
        PullPass(EmulatorRun(PKG, definition, root.path, listOf(drive.name), emptyMap()), access) { closed }

    init {
        source.unit = File(dir, "new").also { FakeImage.write("new", it) }.readBytes()
    }

    private fun pull(vararg here: String) = runBlocking { puller.pullSave(over, target, remoteSave, here(*here), true) }

    @Test
    fun theCopyBeforeAPullIsTheGamesOwnAndGoesBack() {
        assertEquals(PullOutcome.Pulled, pull(drive.name))
        assertEquals("new", image.saved)
        val copy = safety.of(target.game.path).single()
        assertEquals("old", FakeImage.read(File(copy.folder, drive.name)))
        assertEquals(
            PullOutcome.Pulled,
            runBlocking { puller.restoreCopy(over, target, copy, listOf(drive.name)) },
        )
        assertEquals("old", image.saved)
        assertEquals("8 GB", drive.readText())
    }

    @Test
    fun aPullThatFailsPartwayPutsTheSaveBack() {
        drive.setLastModified(1_000)
        image.afterWrite = {
            image.afterWrite = {}
            drive.setLastModified(2_000)
            throw IOException("stopped")
        }
        val failed = assertIs<PullOutcome.Failed>(pull(drive.name))
        assertEquals("old", image.saved)
        // The games that come next on the drive know it again by its time.
        assertEquals(setOf(drive.name), failed.putBack.keys)
        // So does one of a game that had no save on the drive when it began.
        image.afterWrite = {
            image.afterWrite = {}
            throw IOException("stopped")
        }
        assertIs<PullOutcome.Failed>(pull())
        assertEquals("8 GB", drive.readText())
    }

    @Test
    fun aPullCutOffWithTheAppPutsTheSaveBackNextTime() {
        image.afterWrite = {
            image.afterWrite = {}
            throw OutOfMemoryError("killed")
        }
        assertFailsWith<OutOfMemoryError> { pull(drive.name) }
        assertEquals("new", image.saved)
        runBlocking { puller.putBacks.pending(PKG, access) }
        assertEquals("old", image.saved)
        assertEquals("8 GB", drive.readText())
        assertEquals(null, records.read().pendingPutBacks[GameKey(PKG, target.game.path)])
    }

    @Test
    fun theSaveOfSomeoneWhoPlayedOnStays() {
        image.afterWrite = {
            // The put-back can't be done at once either.
            image.afterWrite = { throw IOException("still") }
            throw IOException("stopped")
        }
        assertIs<PullOutcome.Incomplete>(pull(drive.name))
        image.afterWrite = {}
        image.saved = "played on"
        runBlocking { puller.putBacks.pending(PKG, access) }
        assertEquals("played on", image.saved)
    }

    /** A drive is changed in place, so half a put-back leaves a save there that is neither the old nor the new one. */
    @Test
    fun aPutBackThatStopsHalfwayOnTheDriveGoesOn() {
        var half = "new"
        image.afterWrite = {
            image.saved = half
            throw IOException("stopped")
        }
        assertIs<PullOutcome.Incomplete>(pull(drive.name))
        half = "half"
        val path = target.game.path
        assertEquals(setOf(path), runBlocking { puller.putBacks.pending(PKG, access) }.waiting.keys)
        image.afterWrite = {
            image.saved = "half again"
            throw OutOfMemoryError("killed")
        }
        assertFailsWith<OutOfMemoryError> { runBlocking { puller.putBacks.pending(PKG, access) } }
        image.afterWrite = {}
        // The drive has the saves of each game, but only this one's goes back.
        val other = GameRecord(2, pkg = PKG, snapshot = mapOf(drive.name to FileEntry(drive.name, false, 1, 1)))
        records.update { it.copy(games = it.games + (GameKey(PKG, "/g/other.iso") to other)) }
        // After the kill nothing tells whether the player saved since, so what is there is kept too.
        assertEquals(
            PutBacks.Done(replaced = listOf(path)),
            runBlocking { puller.putBacks.pending(PKG, access) },
        )
        assertEquals("old", image.saved)
        val copies = safety.of(path).map { FakeImage.read(File(it.folder, drive.name)) }
        assertEquals(setOf("old", "half again"), copies.toSet())
    }

    @Test
    fun anOpenDriveIsLeftAloneUntilItsEmulatorCloses() {
        image.afterWrite = {
            image.afterWrite = {}
            closed = false
            throw IOException("The emulator started")
        }
        assertEquals(PullOutcome.Incomplete, pull(drive.name))
        assertEquals("new", image.saved)
        runBlocking { puller.putBacks.pending(PKG, access) }
        assertEquals("old", image.saved)
        assertEquals("8 GB", drive.readText())
    }

    @Test
    fun anEmptyCopyIsNotRestored() {
        image.saved = null
        assertEquals(PullOutcome.Pulled, pull(drive.name))
        val copy = safety.of(target.game.path).single()
        assertIs<PullOutcome.Failed>(runBlocking { puller.restoreCopy(over, target, copy, listOf(drive.name)) })
        assertEquals("new", image.saved)
        val unnamed = target.copy(game = target.game.copy(identity = null))
        assertIs<PullOutcome.Failed>(runBlocking { puller.restoreCopy(over, unnamed, copy, listOf(drive.name)) })
    }

    private val error get() =
        records
            .read()
            .games[GameKey(PKG, target.game.path)]
            ?.errors
            ?.pull

    @Test
    fun aFirstSaveThatStaysHalfWrittenIsToldTo() {
        image.saved = null
        image.afterWrite = { throw IOException("stopped") }
        assertIs<PullOutcome.Incomplete>(pull(drive.name))
        runBlocking { puller.putBacks.pending(PKG, access) }
        assertTrue("Restore the save again" in error.orEmpty(), "$error")
        assertEquals(emptyMap(), records.read().pendingPutBacks)
    }

    @Test
    fun aFirstSaveThatThePlayerSavedOverIsFine() {
        image.saved = null
        image.failure = Refusal.Io("stopped", byteArrayOf(1))
        assertIs<PullOutcome.Incomplete>(pull(drive.name))
        image.failure = null
        image.saved = "played on"
        assertEquals(PutBacks.Done(), runBlocking { puller.putBacks.pending(PKG, access) })
        assertEquals("played on", image.saved)
        assertEquals(null, error)
    }

    @Test
    fun aFirstSaveKilledBeforeItsFirstWriteIsFine() {
        image.saved = null
        image.beforeNote = { throw OutOfMemoryError("killed") }
        assertFailsWith<OutOfMemoryError> { pull(drive.name) }
        assertEquals(PutBacks.Done(), runBlocking { puller.putBacks.pending(PKG, access) })
    }

    @Test
    fun aFirstSaveThatNeverReachedTheDriveLeavesNoError() {
        image.saved = null
        image.beforeWrite = {
            closed = false
            throw IOException("stopped")
        }
        assertIs<PullOutcome.Incomplete>(pull(drive.name))
        runBlocking { puller.putBacks.pending(PKG, access) }
        assertEquals(null, error)
    }

    @Test
    fun aCopyOfTheOtherKindOfDriveIsNotRestored() {
        assertEquals(PullOutcome.Pulled, pull(drive.name))
        val ofImage = safety.of(target.game.path).single()
        val inFolders = PullPass(over.run.copy(listing = listOf("UDATA/4d530064/a")), access) { true }
        assertIs<PullOutcome.Failed>(runBlocking { puller.restoreCopy(inFolders, target, ofImage, emptyList()) })
        assertEquals("8 GB", drive.readText())
        assertEquals("new", image.saved)
    }

    @Test
    fun aFirstSaveCutOffWithTheAppIsNoLongerWaitedFor() {
        image.saved = null
        image.afterWrite = { throw OutOfMemoryError("killed") }
        assertFailsWith<OutOfMemoryError> { pull(drive.name) }
        val done = runBlocking { puller.putBacks.pending(PKG, access) }
        assertEquals("new", image.saved)
        assertEquals("8 GB", drive.readText())
        assertEquals(emptyMap(), records.read().pendingPutBacks)
        assertEquals(listOf(target.game.path), done.onDrive)
        assertTrue("restore the save again" in done.note().orEmpty())
    }
}
