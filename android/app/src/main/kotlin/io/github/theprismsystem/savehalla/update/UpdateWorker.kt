package io.github.theprismsystem.savehalla.update

import android.app.ActivityManager
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.sees
import io.github.theprismsystem.savehalla.service.RunningEmulators
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.TimeUnit

/** Looks for a new version once a day. With automatic updates on, it also installs one, on an unmetered network. */
@DeviceOnly
class UpdateWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val graph = SyncGraph.get(context)
    private val updates = graph.updates

    override suspend fun doWork(): Result {
        updates.updater.started()
        if (inputData.getBoolean(KEY_INSTALL, false)) return install()
        updates.updater.check()
        val state = updates.updater.read()
        if (isOn() && state.newer.isNotEmpty() && !state.waitsForPlayer) enqueueInstall(applicationContext)
        return Result.success()
    }

    private fun isOn() = graph.settings.read().let { it.autoUpdate && updates.block(it) == null }

    private suspend fun install(): Result =
        when {
            !isOn() -> Result.success()
            !updates.mayInstall || !isFree() -> again()
            else -> {
                updates.updater.install(automatic = true) { handOver ->
                    // Asked again after the download, which gives the player time to start a game.
                    graph.locks.allIdleWithin(0) { if (isOn() && isFree()) handOver() else null }
                }
                val state = updates.updater.read()
                if (state.newer.isEmpty() || state.waitsForPlayer) Result.success() else again()
            }
        }

    /** After some tries, the next daily check starts over. */
    private fun again() = if (runAttemptCount < MOST_TRIES) Result.retry() else Result.success()

    /** Whether an install would interrupt nothing: no sync, no game upload, no emulator, and no player here. */
    private suspend fun isFree(): Boolean =
        !isOnScreen() && graph.uploadingGame.value == null && graph.steps.value.isEmpty() && !emulatorRuns()

    private fun isOnScreen(): Boolean {
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    private suspend fun emulatorRuns(): Boolean {
        val watched = graph.settings.read().watched
        if (watched.isEmpty()) return false
        return coroutineScope {
            val session = graph.launcher(this).attach()?.session
            if (session == null) {
                RunningEmulators.packages.any { it in watched }
            } else {
                try {
                    session.sees(watched)
                } finally {
                    session.close()
                }
            }
        }
    }

    companion object {
        private const val NAME = "update-check"
        private const val INSTALL = "update-install"
        private const val KEY_INSTALL = "install"
        private const val DAY = 1L
        private const val AGAIN_HOURS = 1L
        private const val MOST_TRIES = 6

        fun schedule(context: Context) {
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(DAY, TimeUnit.DAYS).setConstraints(network).build(),
            )
        }

        fun enqueueInstall(context: Context) {
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                INSTALL,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<UpdateWorker>()
                    .setInputData(workDataOf(KEY_INSTALL to true))
                    .setConstraints(network)
                    .setBackoffCriteria(BackoffPolicy.LINEAR, AGAIN_HOURS, TimeUnit.HOURS)
                    .build(),
            )
        }

        fun cancelInstall(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(INSTALL)
        }
    }
}
