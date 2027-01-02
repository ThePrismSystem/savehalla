package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gale
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.Refusal
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.files.Walked
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals

/** Downloads for two games that share a memory card. The first one fails after it wrote to the card. */
class TwoWayPullsTest : PullRunnerFixture() {
    private val card = File(root, CARD).apply { parentFile.mkdirs() }

    private fun failFirst() {
        card.writeText("both games")
        card.setLastModified(1_000)
        restorer.writes = null
        restorer.notes = card.path
        restorer.afterNote = {
            if (restorer.requests.size == 1) {
                restorer.result = RestoreResult.Refused(Refusal.Io("disk full"))
                card.writeText("half")
            } else {
                restorer.result = RestoreResult.Restored(byteArrayOf(9))
                card.writeText("the second game's new save")
            }
        }
    }

    private fun step(target: GameTarget): TwoWayStep {
        val remote = remoteSave.copy(id = 70 + target.romId, romId = target.romId)
        val decision = GameDecision(target, SyncAction.DOWNLOAD, remote, emptyList())
        return TwoWayStep(decision, SyncAction.DOWNLOAD, null, emptyList(), emptyList())
    }

    /** What both downloads come to. The first game has a save on the card already if [firstIsOnIt]. */
    private fun pull(
        over: SaveRootAccess = access,
        firstIsOnIt: Boolean = true,
    ): Pulls {
        failFirst()
        val entries = mapOf(CARD to entryOf(card).copy(path = CARD))
        val held = mapOf(gshe.game.path to entries.filter { firstIsOnIt }, gale.game.path to entries)
        val plan = BackupPlan(emptyList(), emptyList(), held)
        val input =
            TwoWayInput(
                passOver(over, CARD),
                listOf(gshe, gale),
                plan,
                SaveSnapshot(entries),
            ) { SaveSnapshot(entries) to plan }
        val none = CommonSaves(input.targets, RemoteView(emptyMap(), emptyMap()))
        val questions = PullQuestions(none) { _, files -> files.changedAtMs() }
        val pulls = TwoWayPulls(TwoWay(source, runner) { false }, records, input, questions) { emptyMap() }
        return runBlocking { pulls.pull(listOf(step(gshe), step(gale))) }
    }

    private fun asked() =
        records
            .read()
            .conflicts.keys
            .map { it.game.path }

    @Test
    fun aFailedDownloadLeavesTheNextGameOfTheCardAlone() {
        assertEquals(1, pull().pulled)
        assertEquals(emptyList(), asked())
        assertEquals("the second game's new save", card.readText())
    }

    @Test
    fun soDoesOneOfAGameThatWasNotOnTheCardYet() {
        assertEquals(1, pull(firstIsOnIt = false).pulled)
        assertEquals(emptyList(), asked())
    }

    @Test
    fun aSaveMadeOnceTheCardIsBackIsAskedAbout() {
        val played =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) {
                    access.write(path, from)
                    card.writeText("played")
                }
            }
        assertEquals(0, pull(played).pulled)
        assertEquals(listOf(gale.game.path), asked())
        assertEquals("played", card.readText())
    }

    @Test
    fun aSaveMadeBeforeTheCardWasCopiedIsAskedAbout() {
        val played =
            object : SaveRootAccess by access {
                override suspend fun copy(
                    path: String,
                    into: File,
                ) {
                    card.writeText("played")
                    access.copy(path, into)
                }
            }
        assertEquals(0, pull(played).pulled)
        assertEquals(listOf(gale.game.path), asked())
        assertEquals("played", card.readText())
    }

    @Test
    fun aCardThatCannotBeListedAfterwardsIsAskedAbout() {
        var back = false
        val unlisted =
            object : SaveRootAccess by access {
                override suspend fun write(
                    path: String,
                    from: File,
                ) = access.write(path, from).also { back = true }

                override suspend fun walk(
                    root: String,
                    maxDepth: Int,
                ): Walked? {
                    if (back) {
                        back = false
                        throw IOException("busy")
                    }
                    return access.walk(root, maxDepth)
                }
            }
        assertEquals(0, pull(unlisted).pulled)
        assertEquals(listOf(gale.game.path), asked())
    }

    private companion object {
        const val CARD = "GC/MemoryCardA.USA.59.raw"
    }
}
