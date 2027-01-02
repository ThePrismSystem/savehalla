package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.BackupEnvironment
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.sees
import io.github.theprismsystem.savehalla.core.helper.seesBeforeWrite
import io.github.theprismsystem.savehalla.core.match.covers
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.attention
import io.github.theprismsystem.savehalla.core.status.noteError
import io.github.theprismsystem.savehalla.core.sync.EmulatorProblem
import io.github.theprismsystem.savehalla.core.sync.RunFailure
import io.github.theprismsystem.savehalla.core.sync.SkipReason
import io.github.theprismsystem.savehalla.core.sync.StopWhen
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import io.github.theprismsystem.savehalla.core.sync.TwoWay
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.sync.problemOf
import io.github.theprismsystem.savehalla.core.sync.runFailureOf
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.service.attention
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Syncs one emulator: uploads, and in two-way sync pulls. It is queued when the emulator closes and
 * whenever a sync is due.
 */
@DeviceOnly
class SyncEmulatorWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val graph = SyncGraph.get(context)

    override suspend fun doWork(): Result {
        val pkg = inputData.getString(KEY_PACKAGE) ?: return Result.failure()
        val platforms = graph.settings.read().watchedPlatforms(graph.definitions)
        if (!graph.catalog.read().covers(platforms)) keepGoing()
        val first = runLocked(pkg)
        // The first run found more folders with saves, which are locked now too.
        val result = if (stopped != null) runLocked(pkg) else first
        return result.also { ShareSavesWorker.enqueue(applicationContext, pkg) }
    }

    /**
     * The run that stopped for folders it had no locks of, and the records before it. The next one goes on whatever it
     * finds, and tells of both.
     */
    private var stopped: Pair<SyncResult.Skipped, SyncRecords>? = null

    private suspend fun runLocked(pkg: String): Result =
        graph.locks
            .alone(graph.lockKeys(pkg)) {
                // Asked for once the lock is held, as a change of server waits for it.
                val client = graph.romm()
                if (client == null || !graph.settings.read().backsUp(pkg)) {
                    Result.success()
                } else {
                    withContext(Dispatchers.IO) {
                        coroutineScope { withHelper(pkg, client) }
                    }.also { graph.clearSettled(applicationContext) }
                }
            }

    /**
     * Shows the sync in the notification area while RomM's list is still to be read, as in the first sync
     * or for a console new to SaveHalla.
     * Android stops many ordinary jobs after 3 minutes, too short for a large RomM. From the background it can
     * refuse this, and the sync then goes on as an ordinary job.
     */
    private suspend fun keepGoing() {
        try {
            setForeground(
                ForegroundInfo(
                    Notifier.EXPEDITED_ID,
                    graph.notifier.expedited(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            Log.i(TAG, "Android keeps this sync in the background", e)
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(Notifier.EXPEDITED_ID, graph.notifier.expedited())

    private suspend fun kotlinx.coroutines.CoroutineScope.withHelper(
        pkg: String,
        client: RommClient,
    ): Result {
        val isCheck = inputData.getBoolean(KEY_CHECK, false)
        val launched = if (isCheck) graph.startForCheck(this, pkg) else graph.startHelper(this, pkg)
        if (launched !is LaunchResult.Running) {
            // No root, a refusal or a start file to run won't change by itself. The rest may next
            // time.
            return if (launched.worthRetrying()) Result.retry() else Result.success()
        }
        return try {
            run(pkg, client, launched.session)
        } finally {
            graph.steps.update { it - pkg }
            launched.session.close()
        }
    }

    private suspend fun run(
        pkg: String,
        client: RommClient,
        session: HelperSession,
    ): Result =
        runCatching { sync(pkg, client, session) }.fold(
            onSuccess = { ran ->
                when (val problem = ran.first.problemOf()) {
                    EmulatorProblem.Gone -> graph.records.update { it.copy(emulatorErrors = it.emulatorErrors - pkg) }
                    EmulatorProblem.Unchanged -> Unit
                    is EmulatorProblem.Noted -> graph.noteProblem(pkg, problem.message, problem.ran)
                }
                val reported = report(pkg, ran)
                // A helper that went away mid-run can leave games unread. Run again once it's back.
                if (session.isGone) Result.retry() else reported
            },
            onFailure = { failed(pkg, it) },
        )

    /** Notes why the run stopped, tells the player when the reason is new, and retries what's worth retrying. */
    private fun failed(
        pkg: String,
        e: Throwable,
    ): Result {
        val failure = runFailureOf(e)
        Log.w(TAG, "Sync of $pkg stopped: ${e.forLog()}")
        graph.noteProblem(pkg, failure.message)
        // Not a failure to WorkManager, which would drop the runs queued behind this one.
        return if (failure is RunFailure.Retry) Result.retry() else Result.success()
    }

    private suspend fun sync(
        pkg: String,
        client: RommClient,
        session: HelperSession,
    ): Pair<SyncResult, SyncRecords> {
        val tools = EmulatorTools(graph, client, session, pkg)
        val environment =
            BackupEnvironment(
                File(applicationContext.cacheDir, "backup/$pkg"),
                ::versionOf,
                System::currentTimeMillis,
                { path -> graph.uploading.update { if (path == null) it - pkg else it + (pkg to path) } },
                { step -> graph.steps.update { it + (pkg to step) } },
                graph::nameOf,
            ) { path, into ->
                tools.access.copy(path, into)
            }
        val runner = BackupRunner(tools.collector, client, graph.records, graph.syncSettings, environment)
        graph.safety.prune(
            graph.records
                .read()
                .pendingPutBacks.values
                .toSet(),
        )
        // Another build that runs can write its saves in the same folder.
        val sees: suspend (String) -> Boolean = { session.sees(graph.sharing(it)) }
        val twoWay = TwoWay(client.sync, tools.puller) { session.seesBeforeWrite(graph.sharing(it)) }
        val before = stopped?.second ?: graph.records.read()
        // A check, unlike a close, can find the emulator open and halfway through writing a save.
        val running = if (inputData.getBoolean(KEY_CHECK, false)) sees else null
        val ran = tools.sync.sync(pkg, tools.access, runner, twoWay, StopWhen(running, stopped == null))
        if (ran is SyncResult.Skipped && ran.reason == SkipReason.NEW_FOLDERS) stopped = ran to before
        val note = stopped?.first?.note
        return (if (ran is SyncResult.Ran && note != null) ran.telling(note) else ran) to before
    }

    private fun report(
        pkg: String,
        ran: Pair<SyncResult, SyncRecords>,
    ): Result {
        val (result, before) = ran
        if (result !is SyncResult.Ran) return Result.success()
        graph.waiting.update { it.after(pkg, result.outcome) }
        val asked = graph.pending.read()
        graph.pending.update { it.copy(byEmulator = it.byEmulator + (pkg to result.needsAnswer)) }
        val which = asked.firstNew(pkg, result.needsAnswer)
        graph.notifier.attention(result.attention(before, graph.records.read(), which))
        return when (val outcome = result.outcome) {
            is BackupOutcome.Retry -> Result.retry()
            BackupOutcome.SignedOut -> {
                graph.account.markSignedOut()
                graph.notifier.attention(AttentionKind.SIGNED_OUT, null)
                Result.success()
            }
            is BackupOutcome.NeedsProfile -> {
                // Asked once for the same profiles. Choosing one queues the next run.
                if (before.profileChoices[pkg] != outcome.profiles) {
                    graph.notifier.attention(AttentionKind.NEEDS_PROFILE, graph.nameOf(pkg), about = pkg)
                }
                Result.success()
            }
            else -> Result.success()
        }
    }

    private fun versionOf(pkg: String): String = PackageVersions.of(applicationContext, pkg).orEmpty()

    companion object {
        const val KEY_PACKAGE = "package"
        private const val KEY_CHECK = "check"
        const val TAG = "sync"
        private const val BACKOFF_SECONDS = 30L

        fun tag(pkg: String) = SYNC_TAG + pkg

        /** Queues a sync of each emulator with a restore that was cut off, which puts the save back. */
        fun enqueuePutBacks(context: Context) {
            val waiting =
                SyncGraph
                    .get(context)
                    .records
                    .read()
                    .pendingPutBacks.keys
            waiting.map { it.pkg }.distinct().forEach { enqueue(context, it, check = true) }
        }

        /**
         * [check] marks the periodic check's syncs, which skip an emulator the helper sees running. With
         * [catchUp], an emulator whose sync is still to finish gets no other.
         */
        fun enqueue(
            context: Context,
            pkg: String,
            check: Boolean = false,
            catchUp: Boolean = false,
        ) {
            val request =
                OneTimeWorkRequestBuilder<SyncEmulatorWorker>()
                    .setInputData(workDataOf(KEY_PACKAGE to pkg, KEY_CHECK to check))
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                    .addTag(TAG)
                    .addTag(tag(pkg))
                    .build()
            WorkManager.getInstance(context).join("sync-$pkg", request, check, catchUp)
        }
    }
}

/** Notes [message] as what's wrong with the emulator, and tells the player when it's new. */
private fun SyncGraph.noteProblem(
    pkg: String,
    message: String,
    ran: Boolean = false,
) {
    val kind = records.noteError(pkg, EmulatorError(message, System.currentTimeMillis(), ran))
    if (kind != null) notifier.attention(kind, nameOf(pkg), message, pkg)
}
