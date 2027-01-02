package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gci
import io.github.theprismsystem.savehalla.core.backup.BackupFixtures.gshe
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Android stops the sync during a pull, as when the Wi-Fi goes. The app lives on, and the player goes on to play. */
class CancelledPullTest : PullRunnerFixture() {
    private val save get() = File(root, gci(gshe))

    /** Pulls in a job that [stopAt] gets to cancel. */
    private fun cancelledPull(stopAt: (cancel: () -> Unit) -> PullPass) =
        runBlocking {
            var job: Job? = null
            val stopping = stopAt { job?.cancel() }
            job =
                launch(start = CoroutineStart.LAZY) {
                    runner.pullSave(stopping, gshe, remoteSave, here(gci(gshe)), false)
                }
            job.join()
        }

    private fun playThenSettle() {
        save.writeText("two hours of play")
        runBlocking { runner.putBacks.pending(PKG, access) }
        assertEquals("two hours of play", save.readText())
    }

    @Test
    fun aStopWhileTheSaveIsWrittenWaitsForIt() {
        cancelledPull { cancel ->
            restorer.notes = save.path
            restorer.afterNote = { cancel() }
            pass
        }
        assertEquals("restored save", save.readText())
        assertNull(pendingPutBack())
        playThenSettle()
    }

    @Test
    fun aStopRightBeforeTheFirstWriteLeavesNoPutBack() {
        cancelledPull { cancel ->
            var asked = 0
            PullPass(run, access) {
                if (++asked == 2) cancel()
                true
            }
        }
        assertNull(pendingPutBack())
        playThenSettle()
    }
}
