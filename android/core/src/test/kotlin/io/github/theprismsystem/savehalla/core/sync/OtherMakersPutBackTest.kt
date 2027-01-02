package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.PutBackEnd
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** A pull that stops partway after it wrote to a file that is another game's too. */
class OtherMakersPutBackTest : PullRunnerFixture() {
    private val sunshine =
        gshe.copy(game = gshe.game.copy(identity = gshe.game.identity?.copy(saveId = "GSHE", maker = "01")))
    private val mod = GameKey(PKG, "/g/mod.iso")
    private val theirs = "GC/USA/Card A/04-GSHE-Save.gci"
    private val own = File(root, gci(gshe))
    private val other = File(root, theirs)

    private fun pull(over: SaveRootAccess = access) =
        runBlocking { runner.pullSave(passOver(over), sunshine, remoteSave, here(gci(gshe)), false) }

    private fun pending() = runBlocking { runner.putBacks.pending(PKG, access) }

    private fun knowTheMod() =
        records.update {
            val snapshot = mapOf(theirs to FileEntry(theirs, false, 1, 1))
            it.copy(games = it.games + (mod to GameRecord(2, snapshot, pkg = PKG)))
        }

    private fun killed() {
        other.writeText("newer")
        restorer.adds = theirs
        restorer.dies = OutOfMemoryError("killed")
        assertFailsWith<OutOfMemoryError> { pull() }
        restorer.dies = null
    }

    /** Nothing tells whether the other game was played since, so its file is kept for that game. */
    @Test
    fun aSaveOfTheOtherGameSinceTheAppWasKilledIsAmongItsOlderSaves() {
        knowTheMod()
        killed()
        other.writeText("played")
        pending()
        assertEquals("newer", other.readText())
        assertEquals("old save", own.readText())
        val copy = safetyIn(safetyDir) { NOW }.of(mod.path).single()
        assertEquals("played", File(copy.folder, theirs).readText())
        assertEquals(PutBackEnd.REPLACED, records.read().putBackNews[mod]?.end)
        // The note doesn't say that this game's older save has it, as a restore of that leaves it out.
        assertEquals(emptySet(), records.read().putBackNews[GameKey(PKG, gshe.game.path)]?.cards)
    }

    @Test
    fun withoutAnotherGameForItTheFileIsKeptWithThisOnes() {
        killed()
        pending()
        assertEquals("newer", other.readText())
        val copies = safetyIn(safetyDir) { NOW }.of(gshe.game.path)
        assertEquals(1, copies.count { File(it.folder, theirs).takeIf(File::exists)?.readText() == "added" })
    }

    /** The restore failed, and so did the put-back, so what it left in each file is known. */
    private fun halfBack(before: String?) {
        knowTheMod()
        if (before == null) other.delete() else other.writeText(before)
        restorer.adds = theirs
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        val full =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) = throw IOException("disk full")

                override suspend fun remove(path: String) = throw IOException("disk full")
            }
        assertEquals(PullOutcome.Incomplete, pull(full))
        assertEquals("added", other.readText())
    }

    @Test
    fun aSaveOfTheOtherGameSinceThenStaysAndThisOneGoesBack() {
        halfBack("newer")
        other.writeText("played")
        pending()
        assertEquals("played", other.readText())
        assertEquals("old save", own.readText())
        assertEquals(emptyMap(), records.read().putBackNews)
        assertEquals(emptyMap(), records.read().pendingPutBacks)
    }

    @Test
    fun aSaveOfThisGameSinceThenStaysAndTheOtherOneGoesBack() {
        for (before in listOf("newer", null)) {
            own.writeText("old save")
            halfBack(before)
            own.writeText("played")
            pending()
            assertEquals("played", own.readText())
            assertEquals(before, other.takeIf { it.exists() }?.readText())
            assertEquals(emptyMap(), records.read().putBackNews)
        }
    }

    /** Written to, the card would look played on, and the game that waits would stay half restored. */
    @Test
    fun aCardThatWaitsToGoBackTakesNoOtherGamesSave() {
        val card = File(root, "memcards/Mcd001.ps2").apply { parentFile.mkdirs() }.apply { writeText("card") }
        restorer.adds = "memcards/Mcd001.ps2"
        restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
        val full =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) = throw IOException("disk full")
            }
        val withCard = { over: SaveRootAccess -> passOver(over, "memcards/Mcd001.ps2") }
        runBlocking { runner.pullSave(withCard(full), gshe, remoteSave, here(), false) }
        assertEquals("added", card.readText())
        restorer.result = RestoreResult.Restored(byteArrayOf(9))
        val next = { runBlocking { runner.pullSave(withCard(access), gale, remoteSave, here(), false) } }
        assertContains(assertIs<PullOutcome.Failed>(next()).reason, "Mcd001.ps2")
        pending()
        assertEquals("card", card.readText())
        assertEquals(PullOutcome.Pulled, next())
    }
}
