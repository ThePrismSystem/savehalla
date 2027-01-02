package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.seesBeforeWrite
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.sync.RunFailure
import io.github.theprismsystem.savehalla.core.sync.TwoWay
import io.github.theprismsystem.savehalla.core.sync.WaitingPutBacks
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.sync.runFailureOf
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Puts back the saves that a cut-off restore left half written. A sync does that too, but only with a network, a
 * sign-in that RomM takes and the emulator turned on. This needs none of them.
 */
@DeviceOnly
class PutBackWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val graph = SyncGraph.get(context)

    override suspend fun doWork(): Result {
        // Each gets its turn, also after one that failed.
        val isDone = graph.waitingPutBacks().map { putBack(it) }.all { it }
        return if (isDone || runAttemptCount >= TRIES) Result.success() else Result.retry()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = graph.expeditedInfo()

    /** False when another try can help. */
    private suspend fun putBack(pkg: String): Boolean =
        graph.locks.alone(graph.lockKeys(pkg)) {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    // It is asked for nothing. What writes saves is made with one.
                    val client = graph.romm() ?: return@coroutineScope true
                    val launched = graph.startHelper(this, pkg)
                    if (launched !is LaunchResult.Running) return@coroutineScope !launched.worthRetrying()
                    try {
                        putBack(pkg, client, launched.session)
                    } finally {
                        launched.session.close()
                    }
                }
            }
        }

    private suspend fun putBack(
        pkg: String,
        client: RommClient,
        session: HelperSession,
    ): Boolean =
        runCatching {
            val tools = EmulatorTools(graph, client, session, pkg)
            val twoWay = TwoWay(client.sync, tools.puller) { session.seesBeforeWrite(graph.sharing(it)) }
            val settings = graph.settings.read()
            val syncFollows = settings.backsUp(pkg) && applicationContext.hasRommNetwork()
            val isRemoved = PackageVersions.of(applicationContext, pkg) == null
            val note =
                WaitingPutBacks(graph.stores, graph.definitions)
                    .putBack(pkg, tools.access, twoWay, syncFollows, isRemoved)
            if (note != null && pkg in settings.watched) graph.noteProblem(pkg, note, ran = true)
            // The save that is back may be one that RomM doesn't have.
            val isBack = pkg !in graph.waitingPutBacks()
            // Those that save in the same folder waited for it too.
            val waited = if (isBack) graph.sharing(pkg).filter(settings::backsUp) else emptySet()
            // The sync tells why a save still waits.
            val telling = if (!isBack && syncFollows && runAttemptCount == 0) setOf(pkg) else emptySet()
            (waited + telling).forEach { SyncEmulatorWorker.enqueue(applicationContext, it, check = true) }
            graph.clearSettled(applicationContext)
            isBack
        }.getOrElse { e ->
            val failure = runFailureOf(e)
            Log.w(SyncEmulatorWorker.TAG, "A save of $pkg still waits to go back: ${e.forLog()}")
            failure !is RunFailure.Retry
        }

    companion object {
        private const val NAME = "put-back"
        private const val BACKOFF_SECONDS = 30L

        /** How often this is tried again. The next check, close or start of the app tries after that. */
        private const val TRIES = 5

        /** Queues a run when a save waits to go back. */
        fun enqueue(context: Context) {
            if (SyncGraph.get(context).waitingPutBacks().isEmpty()) return
            val request =
                OneTimeWorkRequestBuilder<PutBackWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                    .build()
            WorkManager.getInstance(context).join(NAME, request)
        }
    }
}

/** The emulators with a save that waits to go back. */
@DeviceOnly
private fun SyncGraph.waitingPutBacks(): List<String> =
    records
        .read()
        .pendingPutBacks.keys
        .map { it.pkg }
        .distinct()
