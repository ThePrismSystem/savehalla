package io.github.theprismsystem.savehalla.work

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.library.CartIdentifier
import io.github.theprismsystem.savehalla.core.library.DiscHeaders
import io.github.theprismsystem.savehalla.core.library.KeptHashes
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.PlatformSlugs
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.sync.upToDate
import io.github.theprismsystem.savehalla.core.upload.GameReads
import io.github.theprismsystem.savehalla.core.upload.GameUploader
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.sigil.SigilGameIdentifier
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Sends RomM the games it lacks, on unmetered networks only. It runs twice a day while the setting
 * is on, and at once when it's turned on. It also runs again soon after a run that had RomM scan,
 * so the games RomM adds are read before the next day's refresh.
 */
@DeviceOnly
class UploadGamesWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val graph = SyncGraph.get(context)

    override suspend fun doWork(): Result = graph.locks.alone(SyncGraph.GAME_UPLOADS) { upload() }

    private suspend fun upload(): Result {
        val settings = graph.settings.read()
        val client = graph.romm()
        if (!settings.uploadGames || settings.signedIn == null || client == null) return Result.success()
        val platforms = settings.watchedPlatforms(graph.definitions)
        val catalogs = CatalogSync(client, graph.catalog, graph.catalogReads)
        // Read afresh every time: the games just sent should show up as RomM's.
        val catalog = suspend { catalogs.upToDate(platforms, graph.times, System.currentTimeMillis(), maxAgeMs = 0) }
        val reader =
            LibraryScanner(
                graph.definitions,
                CartIdentifier(DiscHeaders(SigilGameIdentifier(graph.keys))),
                keys = graph.keys,
            ).reader
        val uploader =
            GameUploader(
                client.games,
                graph.uploads,
                catalog,
                graph.answers::read,
                GameReads(reader::identify, KeptHashes(graph.library, reader)::of),
            ) { path ->
                graph.uploadingGame.value = path
                // Android stops an ordinary job after about 10 minutes, too short for a large game.
                // From the background it may refuse this. The upload then goes on as an ordinary
                // job.
                if (path != null) setForegroundAsync(foreground(File(path).name))
            }
        val games =
            graph.library
                .read()
                .withSaves(graph.records.read())
                .filter { PlatformSlugs.anyOf(platforms, it.platform) }
        return try {
            if (uploader.run(games).followUp) followUp(applicationContext)
            Result.success()
        } catch (_: RommException.Unauthorized) {
            graph.account.markSignedOut()
            graph.notifier.attention(AttentionKind.SIGNED_OUT, null)
            Result.success()
        } catch (_: RommException) {
            Result.retry()
        }
    }

    private fun foreground(game: String) =
        ForegroundInfo(
            Notifier.GAME_UPLOAD_ID,
            graph.notifier.uploadingGame(game),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )

    companion object {
        internal const val NAME = "upload-games"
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
