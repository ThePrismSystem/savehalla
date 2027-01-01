package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.service.RunningEmulators
import java.util.concurrent.TimeUnit

/** Every 6 hours, backs up watched emulators that aren't running, in case a close went unseen. */
@DeviceOnly
class PeriodicCheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = SyncGraph.get(applicationContext).settings.read()
        settings.watched
            .filter { settings.backsUp(it) && it !in RunningEmulators.packages }
            // The status service may not be running to know, so each sync asks the helper too.
            .forEach { SyncEmulatorWorker.enqueue(applicationContext, it, check = true) }
        ShareSavesWorker.enqueue(applicationContext)
        return Result.success()
    }

    companion object {
        const val NAME = "periodic-check"
        private const val HOURS = 6L

        fun schedule(context: Context) {
            WorkManager
                .getInstance(context)
                .enqueueUniquePeriodicWork(
                    NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<PeriodicCheckWorker>(HOURS, TimeUnit.HOURS).build(),
                )
        }
    }
}
