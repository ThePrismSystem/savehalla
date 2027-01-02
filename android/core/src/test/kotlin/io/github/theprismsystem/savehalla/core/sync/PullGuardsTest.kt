package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SigilStateKey
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** What a pull never writes over: a card under another spelling, and the save of another maker's game. */
class PullGuardsTest : PullRunnerFixture() {
    private fun pull(
        pass: PullPass,
        target: GameTarget = gshe,
    ) = runBlocking { runner.pullSave(pass, target, remoteSave, here(gci(gshe)), false) }

    private val folding = passOver(FoldingAccess(access))

    @Test
    fun aFileUnderAnotherSpellingIsNotWrittenOver() {
        for (ending in listOf("ps2", "mcd", "mcr", "gme", "vmp", "raw", "bin", "mc2", "srm")) {
            val live = File(root, "memcards/Card.$ending").apply { parentFile.mkdirs() }.apply { writeText("live") }
            restorer.adds = "memcards/card.$ending"
            val reason = assertIs<PullOutcome.Failed>(pull(folding)).reason
            assertContains(reason, "already has the file Card.$ending")
            assertEquals("live", live.readText())
            assertFalse(File(root, "memcards/card.$ending").exists())
            assertEquals("old save", File(root, gci(gshe)).readText())
            assertEquals(null, pendingPutBack())
        }
    }

    /** A folder card that sigil takes for a missing one gets all of its files anew. */
    @Test
    fun aFolderUnderAnotherSpellingIsNotWrittenInto() {
        File(root, "memcards/Card.ps2/SAVE/icon.sys").apply { parentFile.mkdirs() }.writeText("live")
        File(root, "memcards/card.ps2").mkdirs()
        File(root, "memcards/card.ps2").delete()
        restorer.adds = null
        restorer.notes = File(root, "memcards/card.ps2/SAVE/data").path
        assertContains(assertIs<PullOutcome.Failed>(pull(folding)).reason, "already has the file Card.ps2")
    }

    @Test
    fun aCardThatIsNotThereYetIsMade() {
        File(root, "memcards/Other.ps2").apply { parentFile.mkdirs() }.writeText("other")
        restorer.adds = "memcards/card.ps2"
        assertEquals(PullOutcome.Pulled, pull(folding))
        File(root, "memcards/Card2.ps2").writeText("live")
        restorer.adds = "memcards/card2.ps2"
        // Here they are two files, and the emulator looks for the second.
        assertEquals(PullOutcome.Pulled, pull(pass))
        assertEquals("live", File(root, "memcards/Card2.ps2").readText())
    }

    /** With a part of the folder unread, the other spelling can be in the rest. */
    @Test
    fun aFolderThatCantBeReadWholeIsNotWrittenInto() {
        File(root, "memcards/Card.ps2").apply { parentFile.mkdirs() }.writeText("live")
        val cut =
            object : SaveRootAccess by FoldingAccess(access) {
                override suspend fun walk(
                    root: String,
                    maxDepth: Int,
                ) = access.walk(root, maxDepth)?.copy(entries = emptyList(), truncated = true)
            }
        restorer.adds = "memcards/card.ps2"
        val outcome = runBlocking { runner.pullSave(passOver(cut), gshe, remoteSave, here(), false) }
        assertContains(assertIs<PullOutcome.Failed>(outcome).reason, "every file")
        assertEquals("live", File(root, "memcards/Card.ps2").readText())
    }

    private val sunshine =
        gshe.copy(game = gshe.game.copy(identity = gshe.game.identity?.copy(saveId = "GSHE", maker = "01")))
    private val theirs = "GC/USA/Card A/04-GSHE-Save.gci"

    /** A unit of an earlier version can hold the saves of a game and a mod of it. */
    @Test
    fun theSaveOfAnotherMakersGameStaysAsItWas() {
        File(root, theirs).writeText("newer")
        restorer.adds = theirs
        assertEquals(PullOutcome.Pulled, pull(pass, sunshine))
        assertEquals("newer", File(root, theirs).readText())
        assertEquals("restored save", File(root, gci(gshe)).readText())
        File(root, theirs).delete()
        assertEquals(PullOutcome.Pulled, pull(pass, sunshine))
        assertFalse(File(root, theirs).exists())
    }

    @Test
    fun aSaveOfAnotherMakersGameThatCantGoBackUndoesThePull() {
        File(root, theirs).writeText("newer")
        restorer.adds = theirs
        var fails = 1
        val full =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) = if (path.endsWith(theirs) && fails-- > 0) throw IOException("full") else access.write(path, from)
            }
        assertIs<PullOutcome.Failed>(pull(passOver(full), sunshine))
        assertEquals("newer", File(root, theirs).readText())
        assertEquals("old save", File(root, gci(gshe)).readText())
    }

    /** One state for both would hold the hash of the other game's save. */
    @Test
    fun eachMakersGameHasAStateOfItsOwn() {
        restorer.writes = null
        assertEquals(PullOutcome.Pulled, pull(pass, sunshine))
        val first = restorer.requests.single().first
        // The state of the platform can be of the other game, and the record knows what was synced last.
        assertEquals(null, first.collect.state)
        assertEquals(true, first.overwriteLocal)
        val kept = records.read().sigilState.keys - SIGIL_KEY
        assertEquals(setOf(SigilStateKey.parse("$PKG:gamecube/$LAYOUT/GSHE01")), kept)
    }
}
