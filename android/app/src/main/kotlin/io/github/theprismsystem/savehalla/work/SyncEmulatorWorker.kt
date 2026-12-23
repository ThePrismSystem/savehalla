package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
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
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Running
import io.github.theprismsystem.savehalla.core.helper.RunningPackages
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.sync.EmulatorSync
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.PullEnvironment
import io.github.theprismsystem.savehalla.core.sync.PullRunner
import io.github.theprismsystem.savehalla.core.sync.RoutedRootAccess
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.SyncClock
import io.github.theprismsystem.savehalla.core.sync.SyncResult
import io.github.theprismsystem.savehalla.core.sync.TwoWay
import io.github.theprismsystem.savehalla.files.FileAccessFor
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
import io.github.theprismsystem.savehalla.service.AttentionKind
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.sigil.SigilGameIdentifier
import io.github.theprismsystem.savehalla.sigil.SigilSaveCollector
import io.github.theprismsystem.savehalla.sigil.SigilSaveRestorer
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
            graph.notifier.attention(AttentionKind.HELPER_STOPPED, null)
            return Result.success()
        }
        return try {
            report(pkg, sync(pkg, client, launched.session))
        } finally {
            launched.session.close()
        }
    }

    private suspend fun sync(
        pkg: String,
        client: RommClient,
        session: HelperSession,
    ): Pair<SyncResult, SyncRecords> {
        val access = RoutedRootAccess(HelperRootAccess(session), LocalRootAccess())
        val collector = SigilSaveCollector { root -> FileAccessFor.pick(root, session) }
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
        val now = System::currentTimeMillis
        val safety = SafetyCopies(File(applicationContext.filesDir, "safety"), now).also { it.prune() }
        val puller =
            PullRunner(
                client.sync,
                SigilSaveRestorer { root -> FileAccessFor.pick(root, session) },
                graph.records,
                graph.settings::read,
                PullEnvironment(safety, now, File(applicationContext.cacheDir, "pull/$pkg")),
            )
        val twoWay = TwoWay(client.sync, puller) { running(session, pkg) }
        val sync =
            EmulatorSync(
                graph.stores,
                graph.definitions,
                LibraryScanner(graph.definitions, SigilGameIdentifier()),
                CatalogSync(client, graph.catalog),
                collector,
                SyncClock(System::currentTimeMillis) { delay(it) },
            )
        val before = graph.records.read()
        return sync.sync(pkg, access, runner, twoWay) to before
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
            BackupOutcome.SignedOut -> {
                graph.account.markSignedOut()
                graph.notifier.attention(AttentionKind.SIGNED_OUT, null)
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
        newRommRefusal(before)?.let { (path, answer) ->
            notifier.attention(AttentionKind.UPLOAD_FAILED, File(path).name, answer)
        }
        graph.records
            .read()
            .conflicts.values
            .firstOrNull { it.key !in before.conflicts }
            ?.let { notifier.attention(AttentionKind.CONFLICT, File(it.path).name) }
        result.deferred.firstOrNull()?.let { notifier.attention(AttentionKind.NEWER_IN_ROMM, File(it).name) }
    }

    /** A game RomM refused in this run and not before, with what RomM answered. */
    private fun newRommRefusal(before: SyncRecords): Pair<String, String>? =
        graph.records
            .read()
            .games
            .entries
            .firstOrNull { (path, record) ->
                record.lastError?.startsWith(ROMM_ANSWERED) == true &&
                    record.lastError != before.games[path]?.lastError
            }?.let { (path, record) -> path to record.lastError.orEmpty().removePrefix(ROMM_ANSWERED) }

    /** The emulators the helper sees running; any other answer counts [pkg] as running, so nothing is pulled. */
    private suspend fun running(
        session: HelperSession,
        pkg: String,
    ): Set<String> = (session.call { Running(it) }.first as? RunningPackages)?.packages?.toSet() ?: setOf(pkg)

    private fun versionOf(pkg: String): String = PackageVersions.of(applicationContext, pkg).orEmpty()

    companion object {
        const val KEY_PACKAGE = "package"
        const val TAG = "sync"
        private const val ROMM_ANSWERED = "RomM answered "
        private const val BACKOFF_SECONDS = 30L

        fun tag(pkg: String) = "sync:$pkg"

        /** The emulator packages a sync run's tags name. */
        fun packagesOf(info: WorkInfo): List<String> =
            info.tags.filter { it.startsWith(tag("")) }.map { it.removePrefix(tag("")) }

        fun enqueue(
            context: Context,
            pkg: String,
        ) {
            val request =
                OneTimeWorkRequestBuilder<SyncEmulatorWorker>()
                    .setInputData(workDataOf(KEY_PACKAGE to pkg))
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
