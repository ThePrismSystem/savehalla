package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.BuildConfig
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.definitions.DefinitionLoader
import io.github.theprismsystem.savehalla.core.start.StartCommand
import io.github.theprismsystem.savehalla.helper.HelperClient
import io.github.theprismsystem.savehalla.start.HelperLauncher
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.start.SuStarter
import io.github.theprismsystem.savehalla.start.ThorServiceStarter
import kotlinx.coroutines.coroutineScope

/** Starts the root helper, as after a boot. */
@DeviceOnly
class StartHelperWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        coroutineScope {
            val version = BuildConfig.VERSION_CODE.toLong()
            val launcher =
                HelperLauncher(
                    starters = listOf(ThorServiceStarter(), SuStarter()),
                    connect = { HelperClient(applicationContext).connect(this) },
                    appVersionCode = version,
                    packages = { DefinitionLoader.loadAll().flatMap { it.packages } },
                    command = { StartCommand.build(applicationContext.packageName, it, version) },
                )
            when (val launched = launcher.ensureRunning(preferred = null)) {
                is LaunchResult.Running -> {
                    launched.session.close()
                    Result.success()
                }
                else -> Result.failure()
            }
        }

    companion object {
        private const val NAME = "start-helper"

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
