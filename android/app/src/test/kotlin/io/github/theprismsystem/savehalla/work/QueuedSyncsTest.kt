package io.github.theprismsystem.savehalla.work

import androidx.work.WorkInfo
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
    }
}
