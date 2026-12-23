package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.coroutineScope

/**
 * Starts the root helper and tells it which emulators to watch. The helper keeps watching after
 * this disconnects, and wakes the app when one of them closes.
 */
@DeviceOnly
class StartHelperWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        coroutineScope {
            val graph = SyncGraph.get(applicationContext)
            val settings = graph.settings.read()
            when (val launched = graph.launcher(this).ensureRunning(preferred = settings.starter)) {
                is LaunchResult.Running -> {
                    try {
                        launched.session.call { Watch(it, settings.watched.toList(), settings.holds) }
                    } finally {
                        launched.session.close()
                    }
                    Result.success()
                }
                else -> Result.failure()
            }
        }

    companion object {
        const val NAME = "start-helper"

        fun enqueue(context: Context) {
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(
                    NAME,
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<StartHelperWorker>().build(),
                )
        }
    }
}
