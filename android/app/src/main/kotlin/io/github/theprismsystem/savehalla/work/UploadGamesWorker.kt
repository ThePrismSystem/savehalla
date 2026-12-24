package io.github.theprismsystem.savehalla.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.upload.GameUploader
import io.github.theprismsystem.savehalla.sigil.SigilGameIdentifier
import java.util.concurrent.TimeUnit

/**
 * Sends RomM the games it lacks, on unmetered networks only: twice a day while the setting is on, at
 * once when it's turned on, and again soon after a run that had RomM scan, so the games it adds are
 * read before the next day's refresh.
 */
@DeviceOnly
class UploadGamesWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = SyncGraph.get(applicationContext)
        val settings = graph.settings.read()
        val client = graph.romm()
        if (!settings.uploadGames || settings.signedIn == null || client == null) return Result.success()
        val platforms =
            graph.definitions
                .filter { definition -> definition.packages.any { it in settings.watched } }
                .flatMap { it.platforms }
                .toSet()
        val catalogs = CatalogSync(client, graph.catalog)
        val catalog =
            suspend {
                try {
                    catalogs
                        .refresh(
                            platforms,
                        ).also { graph.times.update { it.copy(catalogMs = System.currentTimeMillis()) } }
                } catch (_: RommException) {
                    catalogs.cached()
                }
            }
        val uploader =
            GameUploader(
                client.games,
                graph.uploads,
                catalog,
                graph.answers::read,
                LibraryScanner(graph.definitions, SigilGameIdentifier())::ensureHashes,
            ) {
                graph.uploadingGame.value =
                    it
            }
        val games =
            graph.library.read().games.filter { game ->
                game.platform?.let { platform -> platforms.any { PlatformSlugs.same(it, platform) } } == true
            }
        return try {
            if (uploader.run(games).followUp) followUp(applicationContext)
            Result.success()
        } catch (_: RommException) {
            Result.retry()
        }
    }

    companion object {
        private const val NAME = "upload-games"
        private const val SOON = "upload-games-soon"
        private const val HOURS = 12L
        private const val FOLLOW_UP_MINUTES = 15L

        private val unmetered = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()

        /** Runs now and twice a day after. */
        fun schedule(context: Context) {
            val work = WorkManager.getInstance(context)
            work.enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UploadGamesWorker>(HOURS, TimeUnit.HOURS).setConstraints(unmetered).build(),
            )
            work.enqueueUniqueWork(
                SOON,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<UploadGamesWorker>().setConstraints(unmetered).build(),
            )
        }

        fun cancel(context: Context) {
            val work = WorkManager.getInstance(context)
            work.cancelUniqueWork(NAME)
            work.cancelUniqueWork(SOON)
        }

        private fun followUp(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                SOON,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<UploadGamesWorker>()
                    .setConstraints(unmetered)
                    .setInitialDelay(FOLLOW_UP_MINUTES, TimeUnit.MINUTES)
                    .build(),
            )
        }
    }
}
