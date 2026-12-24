package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.SetBootLine
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.coroutineScope

/**
 * Starts the root helper and tells it which emulators to watch. The helper keeps watching after
 * this disconnects, and wakes the app when one of them closes. With the start file, it also keeps
 * the helper's line in the firmware's boot script in step with "Start at boot", and when the
 * helper isn't running, says how to start it from the firmware's menu.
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
            val launched = graph.launcher(this).ensureRunning(preferred = settings.starter)
            graph.helperRunning.value = launched is LaunchResult.Running
            launched.notice()?.let { (kind, detail) -> graph.notifier.attention(kind, null, detail) }
            when (launched) {
                is LaunchResult.Running -> {
                    try {
                        launched.session.call { Watch(it, settings.watched.toList(), settings.holds) }
                        // A firmware without a boot script answers NOT_FOUND, which changes nothing here.
                        if (settings.starter ==
                            StartFile.STARTER
                        ) {
                            launched.session.call { SetBootLine(it, settings.startAtBoot) }
                        }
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

        /**
         * Starts the helper and hands it the watch and hold lists. A start asked for while one runs, as
         * after a setting change during a root prompt, runs again after it with the settings then.
         */
        fun enqueue(context: Context) {
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(
                    NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    OneTimeWorkRequestBuilder<StartHelperWorker>().build(),
                )
        }
    }
}
