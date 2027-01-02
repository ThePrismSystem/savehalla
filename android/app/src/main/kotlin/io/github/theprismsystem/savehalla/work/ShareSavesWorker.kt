package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.service.Notifier
import java.io.File

/**
 * Gives each game that is kept the same its newest save in all its emulators. It runs when one of them closes
 * and at each periodic check. It needs no network.
 */
@DeviceOnly
class ShareSavesWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val graph = SyncGraph.get(context)

    override suspend fun doWork(): Result {
        val ran = graph.shares.run(inputData.getString(KEY_PACKAGE))
        val open = graph.shared.read().openQuestions(graph.settings.read())
        ran.asks.firstOrNull { it in open }?.let {
            graph.notifier.attention(AttentionKind.WHICH_SAVES, File(it).name, about = it)
        }
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        ForegroundInfo(Notifier.EXPEDITED_ID, graph.notifier.expedited())

    companion object {
        private const val KEY_PACKAGE = "package"
        private const val NAME = "share-saves"

        /**
         * As [enqueue], after [pkg] closed without a network. With one, its sync queues the run once the save is in
         * RomM, so that the others need not send it too.
         */
        fun enqueueOffline(
            context: Context,
            pkg: String,
        ) {
            val networks = context.getSystemService(ConnectivityManager::class.java)
            val reached = networks.getNetworkCapabilities(networks.activeNetwork)
            // A sync waits for a network that works, so one without the internet counts as none.
            if (reached?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true) enqueue(context, pkg)
        }

        /** Queues a run for the games of [pkg], or of all emulators, unless no game is kept the same. */
        fun enqueue(
            context: Context,
            pkg: String? = null,
        ) {
            if (!SyncGraph
                    .get(context)
                    .settings
                    .read()
                    .sameSaves.any
            ) {
                return
            }
            val request =
                OneTimeWorkRequestBuilder<ShareSavesWorker>()
                    .setInputData(workDataOf(KEY_PACKAGE to pkg))
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
            WorkManager.getInstance(context).join(NAME, request)
        }
    }
}
