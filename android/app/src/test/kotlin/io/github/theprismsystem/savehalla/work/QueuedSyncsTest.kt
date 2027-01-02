package io.github.theprismsystem.savehalla.work

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.setup.SyncPhase
import io.github.theprismsystem.savehalla.core.sync.SkipReason
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QueuedSyncsTest {
    private fun job(
        pkg: String,
        state: WorkInfo.State,
        attempts: Int = 0,
        marks: Set<String> = emptySet(),
        constraints: Constraints = Constraints.NONE,
    ): WorkInfo {
        val tags = marks + "sync" + "$SYNC_TAG$pkg"
        return WorkInfo(UUID.randomUUID(), state, tags, runAttemptCount = attempts, constraints = constraints)
    }

    /** What beta.1 asked for: a network that Android reached the internet on. */
    private val withInternet = Constraints(requiredNetworkType = NetworkType.CONNECTED)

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

    /** A check leaves out an emulator that runs, so one may not take the place of an upload. */
    @Test
    fun theSyncsHeldBackStartOverAsTheyWere() {
        val jobs =
            listOf(
                job("org.upload", WorkInfo.State.ENQUEUED, attempts = 3),
                job("org.check", WorkInfo.State.ENQUEUED, attempts = 1, marks = setOf(CHECK_TAG)),
                job("org.open", WorkInfo.State.ENQUEUED, attempts = 1, marks = setOf(CHECK_TAG, UNTIL_CLOSED_TAG)),
                job("org.both", WorkInfo.State.ENQUEUED, attempts = 1, marks = setOf(CHECK_TAG)),
                job("org.both", WorkInfo.State.BLOCKED),
                job("org.beta1", WorkInfo.State.ENQUEUED, constraints = withInternet),
                job("org.offline", WorkInfo.State.ENQUEUED),
                job("org.running", WorkInfo.State.RUNNING, attempts = 2),
                job("org.done", WorkInfo.State.SUCCEEDED, attempts = 2),
            )
        val expected =
            mapOf(
                "org.upload" to emptySet(),
                "org.check" to setOf(CHECK_TAG),
                "org.open" to setOf(CHECK_TAG, UNTIL_CLOSED_TAG),
                "org.both" to emptySet(),
                "org.beta1" to emptySet(),
            )
        assertEquals(expected, jobs.heldBack())
    }

    /** Or the first sync of an emulator that is open would count as done with nothing in RomM. */
    @Test
    fun aFirstSyncOfAnOpenEmulatorRunsAgain() {
        val open = SyncResult.Skipped(SkipReason.RUNNING)
        val first = setOf(CHECK_TAG, UNTIL_CLOSED_TAG)
        assertTrue(open.isForLater(first))
        assertFalse(open.isForLater(setOf(CHECK_TAG)))
        assertFalse(SyncResult.Skipped(SkipReason.NO_SAVE_ROOT).isForLater(first))
        assertFalse(SyncResult.Ran(BackupOutcome.Done(0, 0), emptyList()).isForLater(first))
        val again =
            listOf(job("org.open", WorkInfo.State.ENQUEUED, attempts = 1, marks = setOf(CHECK_TAG, UNTIL_CLOSED_TAG)))
        assertEquals(SyncPhase.LATER, again.phaseOf("org.open", failed = false))
    }

    @Test
    fun aNewSyncReplacesOneThatWaitsForTheInternet() {
        val beta1 = job("org.a", WorkInfo.State.ENQUEUED, constraints = withInternet)
        assertEquals(ExistingWorkPolicy.REPLACE, listOf(beta1).joinPolicy(check = false))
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
                job("org.failed", WorkInfo.State.FAILED),
            )
        assertEquals(SyncPhase.PROBLEM, jobs.phaseOf("org.failed", failed = false))
        assertEquals(SyncPhase.RUNNING, jobs.phaseOf("org.running", failed = false))
        assertEquals(SyncPhase.WAITING, jobs.phaseOf("org.offline", failed = false))
        assertEquals(SyncPhase.WAITING, jobs.phaseOf("org.none", failed = false))
        assertEquals(SyncPhase.LATER, jobs.phaseOf("org.retry", failed = false))
        assertEquals(SyncPhase.PROBLEM, jobs.phaseOf("org.retry", failed = true))
        assertEquals(SyncPhase.DONE, jobs.phaseOf("org.done", failed = false))
    }
}
