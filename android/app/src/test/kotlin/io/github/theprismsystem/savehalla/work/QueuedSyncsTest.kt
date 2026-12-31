package io.github.theprismsystem.savehalla.work

import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import io.github.theprismsystem.savehalla.core.setup.SyncPhase
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class QueuedSyncsTest {
    private fun job(
        pkg: String,
        state: WorkInfo.State,
        attempts: Int = 0,
    ) = WorkInfo(UUID.randomUUID(), state, setOf("sync", "$SYNC_TAG$pkg"), runAttemptCount = attempts)

    @Test
    fun aJobThatNeverRanIsQueuedLikeOneToTryAgain() {
        val jobs =
            listOf(
                job("org.offline", WorkInfo.State.ENQUEUED),
                job("org.retry", WorkInfo.State.ENQUEUED, attempts = 2),
                job("org.behind", WorkInfo.State.BLOCKED),
                job("org.running", WorkInfo.State.RUNNING),
                job("org.done", WorkInfo.State.SUCCEEDED),
            )
        assertEquals(setOf("org.offline", "org.retry", "org.behind"), jobs.queuedPackages())
        assertEquals(3, jobs.queued().size)
        // The first sync doesn't wait for a second try, which can be hours away.
        assertEquals(setOf("org.offline", "org.behind", "org.running"), jobs.untriedPackages())
    }

    @Test
    fun aNewSyncReplacesOneThatWaitsToTryAgain() {
        val waiting = job("org.a", WorkInfo.State.ENQUEUED, attempts = 3)
        val behind = job("org.a", WorkInfo.State.BLOCKED)
        assertEquals(ExistingWorkPolicy.REPLACE, listOf(waiting, behind).joinPolicy(check = false))
        // A check would skip an emulator that runs, and the upload with it.
        assertEquals(ExistingWorkPolicy.KEEP, listOf(waiting, behind).joinPolicy(check = true))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, listOf(behind).joinPolicy(check = true))
        // One that runs, or has yet to run once, keeps its turn.
        val running = job("org.a", WorkInfo.State.RUNNING, attempts = 3)
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, listOf(running, behind).joinPolicy(check = false))
        val offline = job("org.a", WorkInfo.State.ENQUEUED)
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, listOf(offline).joinPolicy(check = false))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, emptyList<WorkInfo>().joinPolicy(check = false))
    }

    /** The first sync of all emulators is under way when the helper it starts asks for a check of them. */
    @Test
    fun aCatchUpLeavesTheSyncsUnderWay() {
        val running = job("org.a", WorkInfo.State.RUNNING)
        val offline = job("org.a", WorkInfo.State.ENQUEUED)
        val done = job("org.a", WorkInfo.State.SUCCEEDED)
        assertEquals(ExistingWorkPolicy.KEEP, listOf(done, running).joinPolicy(check = true, catchUp = true))
        assertEquals(ExistingWorkPolicy.KEEP, listOf(offline).joinPolicy(check = true, catchUp = true))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, listOf(done).joinPolicy(check = true, catchUp = true))
    }

    @Test
    fun eachEmulatorsFirstSyncHasAPhase() {
        val jobs =
            listOf(
                job("org.running", WorkInfo.State.RUNNING, attempts = 1),
                job("org.offline", WorkInfo.State.ENQUEUED),
                job("org.retry", WorkInfo.State.ENQUEUED, attempts = 2),
                job("org.done", WorkInfo.State.SUCCEEDED),
            )
        assertEquals(SyncPhase.RUNNING, jobs.phaseOf("org.running", failed = false))
        assertEquals(SyncPhase.WAITING, jobs.phaseOf("org.offline", failed = false))
        assertEquals(SyncPhase.WAITING, jobs.phaseOf("org.none", failed = false))
        assertEquals(SyncPhase.LATER, jobs.phaseOf("org.retry", failed = false))
        assertEquals(SyncPhase.PROBLEM, jobs.phaseOf("org.retry", failed = true))
        assertEquals(SyncPhase.DONE, jobs.phaseOf("org.done", failed = false))
    }
}
