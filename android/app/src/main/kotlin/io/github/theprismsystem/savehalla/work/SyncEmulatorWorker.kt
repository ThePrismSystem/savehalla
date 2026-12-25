package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.BackupEnvironment
import io.github.theprismsystem.savehalla.core.backup.BackupOutcome
import io.github.theprismsystem.savehalla.core.backup.BackupRunner
import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.pathOfKey
import io.github.theprismsystem.savehalla.core.backup.withEmulatorError
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Running
import io.github.theprismsystem.savehalla.core.helper.sees
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.RoutedRootAccess
import io.github.theprismsystem.savehalla.core.sync.RunFailure
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import io.github.theprismsystem.savehalla.core.sync.TwoWay
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.sync.runFailureOf
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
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

/** Uploads one emulator's changed saves; enqueued when the emulator closes. */
@DeviceOnly
class SyncEmulatorWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val graph = SyncGraph.get(context)

    override suspend fun doWork(): Result {
        val pkg = inputData.getString(KEY_PACKAGE) ?: return Result.failure()
        val client = graph.romm()
        return if (client == null || !graph.settings.read().backsUp(pkg)) {
            Result.success()
        } else {
            withContext(Dispatchers.IO) { coroutineScope { withHelper(pkg, client) } }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(Notifier.EXPEDITED_ID, graph.notifier.expedited())

    private suspend fun kotlinx.coroutines.CoroutineScope.withHelper(
        pkg: String,
        client: RommClient,
    ): Result {
        val launched = graph.launcher(this).ensureRunning(graph.settings.read().starter)
        graph.helperRunning.value = launched is LaunchResult.Running
        if (launched !is LaunchResult.Running) {
            launched.notice()?.let { (kind, detail) -> graph.notifier.attention(kind, null, detail) }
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
                // A run that fell back to a backup still says why, until a full run clears it.
                val fallback = (ran.first as? SyncResult.Ran)?.fallback
                if (fallback ==
                    null
                ) {
                    graph.records.update { it.copy(emulatorErrors = it.emulatorErrors - pkg) }
                } else {
                    graph.noteProblem(pkg, fallback)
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
        // RomM refused the token before any upload could, as when reading its games.
        if (e is RommException.Unauthorized) return graph.signedOut()
        val failure = runFailureOf(e)
        Log.w(TAG, "Sync of $pkg stopped: ${e.forLog()}")
        graph.noteProblem(pkg, failure.message)
        return if (failure is RunFailure.Retry) Result.retry() else Result.failure()
    }

    private suspend fun sync(
        pkg: String,
        client: RommClient,
        session: HelperSession,
    ): Pair<SyncResult, SyncRecords> {
        val access = RoutedRootAccess(HelperRootAccess(session), LocalRootAccess())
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
        graph.safety.prune()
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
        graph.pending.update { it.copy(byEmulator = it.byEmulator + (pkg to result.needsAnswer)) }
        attend(result, before)
        return when (result.outcome) {
            is BackupOutcome.Retry -> Result.retry()
            BackupOutcome.SignedOut -> graph.signedOut()
            is BackupOutcome.NeedsProfile -> {
                // Asked once; picking a profile queues the next run.
                if (pkg !in before.profileChoices) {
                    graph.notifier.attention(AttentionKind.NEEDS_PROFILE, graph.nameOf(pkg))
                }
                Result.success()
            }
            else -> Result.success()
        }
    }

    /** Asks for what only the player can settle, naming the first game each time. */
    private fun attend(
        result: SyncResult.Ran,
        before: SyncRecords,
    ) {
        val notifier = graph.notifier
        result.needsAnswer.firstOrNull()?.let { notifier.attention(AttentionKind.WHICH_GAME, File(it).name) }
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
                record.lastError
                    ?.takeIf { it != before.games[key]?.lastError }
                    ?.let { pathOfKey(key) to it }
            }

    private fun versionOf(pkg: String): String = PackageVersions.of(applicationContext, pkg).orEmpty()

    companion object {
        const val KEY_PACKAGE = "package"
        private const val KEY_CHECK = "check"
        const val TAG = "sync"
        private const val BACKOFF_SECONDS = 30L

        fun tag(pkg: String) = "sync:$pkg"

        /** The emulator packages a sync run's tags name. */
        fun packagesOf(info: WorkInfo): List<String> =
            info.tags.filter { it.startsWith(tag("")) }.map { it.removePrefix(tag("")) }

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
            WorkManager
                .getInstance(
                    context,
                ).enqueueUniqueWork("sync-$pkg", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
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

/** Marks this device signed out and tells the player; the run has nothing more to do. */
private fun SyncGraph.signedOut(): ListenableWorker.Result {
    account.markSignedOut()
    notifier.attention(AttentionKind.SIGNED_OUT, null)
    return ListenableWorker.Result.success()
}
