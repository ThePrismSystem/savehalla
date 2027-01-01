package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.drive.DriveSaves
import io.github.theprismsystem.savehalla.core.drive.FakeImage
import io.github.theprismsystem.savehalla.core.library.GameIdentity
import io.github.theprismsystem.savehalla.core.library.LocalGame
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** A pull for X1 BOX, whose drive has the saves of every game. The copy before it is only of the game's own. */
class DrivePullTest : PullRunnerFixture() {
    private val halo = GameIdentity("xbox", "MS-100", "4D530064", "MS-100", 0)
    private val target = GameTarget(LocalGame("/a.iso", 1, 1, "xbox", halo, null), 1, "/a.iso")
    private val drive = File(root, "hdd.img").apply { writeText("8 GB") }
    private val image = FakeImage()
    private val safety = SafetyCopies(safetyDir, { NOW })
    private val puller =
        PullRunner(
            source,
            image,
            records,
            { settings },
            PullEnvironment(safety, { NOW }, tempDir, drives = DriveSaves(image, image) { halo }),
        )
    private val definition = DefinitionLoader.loadAll().single { it.id == "x1-box" }
    private val over =
        PullPass(EmulatorRun(PKG, definition, root.path, listOf(drive.name), emptyMap()), access) { true }

    init {
        source.unit = "new".toByteArray()
    }

    private fun pull(vararg here: String) = runBlocking { puller.pullSave(over, target, remoteSave, here(*here), true) }

    @Test
    fun theCopyBeforeAPullIsTheGamesOwnAndGoesBack() {
        assertEquals(PullOutcome.Pulled, pull(drive.name))
        assertEquals("new", image.saved)
        val copy = safety.of(target.game.path).single()
        assertEquals("old", File(copy.folder, drive.name).readText())
        assertEquals(
            PullOutcome.Pulled,
            runBlocking { puller.restoreCopy(over, target, copy, listOf(drive.name)) },
        )
        assertEquals("old", image.saved)
        assertEquals("8 GB", drive.readText())
    }

    @Test
    fun aPullThatFailsPartwayPutsTheSaveBack() {
        image.afterWrite = {
            image.afterWrite = {}
            throw IOException("stopped")
        }
        assertIs<PullOutcome.Failed>(pull(drive.name))
        assertEquals("old", image.saved)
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
}
