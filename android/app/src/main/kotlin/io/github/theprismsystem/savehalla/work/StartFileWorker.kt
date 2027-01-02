package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.ScriptStarter
import io.github.theprismsystem.savehalla.start.running
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.TimeUnit

/**
 * Deletes the start file when the player hasn't run it in time, as another app could change it. WorkManager
 * runs this also when Android ended the app meanwhile.
 */
@DeviceOnly
class StartFileWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        coroutineScope {
            ScriptStarter().started()
            val graph = SyncGraph.get(applicationContext)
            val running = graph.launcher(this).running() != null
            graph.helperRunning.value = running
            // The steps to run the file no longer work.
            if (graph.helperProblem.value is LaunchResult.NeedsPlayer) {
                graph.helperProblem.value = LaunchResult.NeedsTap.takeUnless { running }
            }
            if (!running && graph.settings.read().backupStarted) graph.notifier.helperStopped(LaunchResult.NeedsTap)
            Result.success()
        }

    companion object {
        private const val NAME = "start-file"

        /** Deletes the file once its time is up, counted from now. */
        fun enqueue(context: Context) {
            val request =
                OneTimeWorkRequestBuilder<StartFileWorker>()
                    .setInitialDelay(StartFile.KEPT_MS, TimeUnit.MILLISECONDS)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
