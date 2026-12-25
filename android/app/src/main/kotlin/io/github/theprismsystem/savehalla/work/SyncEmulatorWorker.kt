package io.github.theprismsystem.savehalla.work

import android.content.Context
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
import io.github.theprismsystem.savehalla.core.backup.withEmulatorError
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.sees
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.sync.EmulatorProblem
import io.github.theprismsystem.savehalla.core.sync.RunFailure
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import io.github.theprismsystem.savehalla.core.sync.TwoWay
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.sync.problemOf
import io.github.theprismsystem.savehalla.core.sync.runFailureOf
import io.github.theprismsystem.savehalla.helper.routedAccess
import io.github.theprismsystem.savehalla.service.AttentionKind
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.sigil.SaveTools
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** Syncs one emulator: uploads, and in two-way sync pulls; queued when it closes and whenever a sync is due. */
@DeviceOnly
class SyncEmulatorWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val graph = SyncGraph.get(context)

    override suspend fun doWork(): Result {
        val pkg = inputData.getString(KEY_PACKAGE) ?: return Result.failure()
        return graph.locks.alone(pkg) {
            // Asked for once the lock is held, as a change of server waits for it.
            val client = graph.romm()
            if (client == null || !graph.settings.read().backsUp(pkg)) {
                Result.success()
            } else {
                withContext(Dispatchers.IO) { coroutineScope { withHelper(pkg, client) } }
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(Notifier.EXPEDITED_ID, graph.notifier.expedited())

    private suspend fun kotlinx.coroutines.CoroutineScope.withHelper(
        pkg: String,
        client: RommClient,
    ): Result {
        val launched = graph.startHelper(this, pkg)
        if (launched !is LaunchResult.Running) {
            // No root, a refusal or a start file to run won't change by itself; the rest may next time.
            return if (launched.worthRetrying()) Result.retry() else Result.success()
        }
        return try {
            run(pkg, client, launched.session)
        } finally {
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
                when (val problem = ran.first.problemOf(graph.nameOf(pkg))) {
                    EmulatorProblem.Gone -> graph.records.update { it.copy(emulatorErrors = it.emulatorErrors - pkg) }
                    EmulatorProblem.Unchanged -> Unit
                    is EmulatorProblem.Noted -> graph.noteProblem(pkg, problem.message)
                }
                val reported = report(pkg, ran)
                // A helper that went away mid-run can leave games unread; run again once it's back.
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
        val access = routedAccess(session, graph.sdCards)
        val collector = SaveTools.collector(session)
        val environment =
            BackupEnvironment(
                File(applicationContext.cacheDir, "backup/$pkg"),
                ::versionOf,
                System::currentTimeMillis,
                { path -> graph.uploading.update { if (path == null) it - pkg else it + (pkg to path) } },
            ) { path, into ->
                access.copy(path, into)
            }
        val runner = BackupRunner(collector, client, graph.records, graph.settings::read, environment)
        graph.safety.prune(
            graph.records
                .read()
                .pendingPutBacks.values
                .toSet(),
        )
        val twoWay = TwoWay(client.sync, graph.pullRunner(client, session, pkg), session::sees)
        val sync = graph.emulatorSync(client, collector)
        val before = graph.records.read()
        // A check, unlike a close, can find the emulator open and halfway through writing a save.
        val unlessRunning = if (inputData.getBoolean(KEY_CHECK, false)) session::sees else null
        return sync.sync(pkg, access, runner, twoWay, unlessRunning) to before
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
        attend(result, before, asked.firstNew(pkg, result.needsAnswer))
        return when (val outcome = result.outcome) {
            is BackupOutcome.Retry -> Result.retry()
            BackupOutcome.SignedOut -> {
                graph.account.markSignedOut()
                graph.notifier.attention(AttentionKind.SIGNED_OUT, null)
                Result.success()
            }
            is BackupOutcome.NeedsProfile -> {
                // Asked once for the same profiles; picking one queues the next run.
                if (before.profileChoices[pkg] != outcome.profiles) {
                    graph.notifier.attention(AttentionKind.NEEDS_PROFILE, graph.nameOf(pkg))
                }
                Result.success()
            }
            else -> Result.success()
        }
    }

    /** Asks for what only the player can settle, naming the first game each time; [which] is new this run. */
    private fun attend(
        result: SyncResult.Ran,
        before: SyncRecords,
        which: String?,
    ) {
        val notifier = graph.notifier
        which?.let { notifier.attention(AttentionKind.WHICH_GAME, File(it).name) }
        newGameError(before)?.let { (path, error) ->
            notifier.attention(AttentionKind.UPLOAD_FAILED, File(path).name, error)
        }
        graph.records
            .read()
            .conflicts.values
            .firstOrNull { it.key !in before.conflicts }
            ?.let { notifier.attention(AttentionKind.CONFLICT, File(it.path).name) }
        result.deferred.firstOrNull()?.let { notifier.attention(AttentionKind.NEWER_IN_ROMM, File(it).name) }
    }

    /** A game whose backup failed in this run for a reason it hadn't failed for before, with that reason. */
    private fun newGameError(before: SyncRecords): Pair<String, String>? =
        graph.records
            .read()
            .games
            .entries
            .firstNotNullOfOrNull { (key, record) ->
                val known =
                    before.games[key]
                        ?.errors
                        ?.all
                        .orEmpty()
                record.errors.all
                    .firstOrNull { it !in known }
                    ?.let { key.path to it }
            }

    private fun versionOf(pkg: String): String = PackageVersions.of(applicationContext, pkg).orEmpty()

    companion object {
        const val KEY_PACKAGE = "package"
        private const val KEY_CHECK = "check"
        const val TAG = "sync"
        private const val BACKOFF_SECONDS = 30L

        fun tag(pkg: String) = SYNC_TAG + pkg

        /** [check] marks the periodic check's syncs, which skip an emulator the helper sees running. */
        fun enqueue(
            context: Context,
            pkg: String,
            check: Boolean = false,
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
            WorkManager.getInstance(context).join("sync-$pkg", request)
        }
    }
}

/** Notes [message] as what's wrong with the emulator's sync, and tells the player when it's new. */
private fun SyncGraph.noteProblem(
    pkg: String,
    message: String,
) {
    var isNew = false
    records.update { all ->
        val (noted, new) = all.withEmulatorError(pkg, EmulatorError(message, System.currentTimeMillis()))
        isNew = new
        noted
    }
    if (isNew) notifier.attention(AttentionKind.SYNC_FAILED, nameOf(pkg), message)
}
