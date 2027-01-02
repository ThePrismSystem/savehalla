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
            val graph = SyncGraph.get(applicationContext)
            // First, as a helper that came from the file says so only while its steps are still noted.
            val running = graph.launcher(this).attach()
            running?.session?.close()
            ScriptStarter().started()
            // The player's time to run it is over, so the steps for it go.
            graph.noteStart(running ?: LaunchResult.NeedsTap, byPlayer = true)
            if (running == null && graph.settings.read().backupStarted) graph.tellProblem()
            Result.success()
        }

    companion object {
        private const val NAME = "start-file"

        /** Deletes the file once its time is up, counted from now. One that [isNew] starts the time again. */
        fun enqueue(
            context: Context,
            isNew: Boolean,
        ) {
            val request =
                OneTimeWorkRequestBuilder<StartFileWorker>()
                    .setInitialDelay(StartFile.KEPT_MS, TimeUnit.MILLISECONDS)
                    .build()
            val policy = if (isNew) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, request)
        }
    }
}
