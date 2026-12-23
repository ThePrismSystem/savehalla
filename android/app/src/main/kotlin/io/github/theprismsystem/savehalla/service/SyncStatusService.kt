package io.github.theprismsystem.savehalla.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.status.StatusInput
import io.github.theprismsystem.savehalla.core.status.StatusModel
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.core.watch.CloseDetector
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps a connection to the root helper while the ongoing notification is on: sees emulators
 * close, queues their uploads, and keeps the notification's one line up to date.
 */
@DeviceOnly
class SyncStatusService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val graph by lazy { SyncGraph.get(this) }

    @Volatile
    private var helperRunning = false
    private var shown: Summary? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val type =
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.UPSIDE_DOWN_CAKE
            ) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        ServiceCompat.startForeground(this, Notifier.STATUS_ID, graph.notifier.status(Summary.Empty), type)
        scope.launch { keepConnected() }
        scope.launch { keepStatus() }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = START_STICKY

    override fun onDestroy() {
        scope.cancel()
        RunningEmulators.packages = emptySet()
        super.onDestroy()
    }

    private suspend fun keepConnected() {
        while (currentCoroutineContext().isActive) {
            val launched = graph.launcher(scope).ensureRunning(graph.settings.read().starter)
            if (launched is LaunchResult.Running) follow(launched.session)
            helperRunning = false
            delay(RECONNECT_MS)
        }
    }

    /** Feeds the helper's events to a close detector until the helper hangs up. */
    private suspend fun follow(session: HelperSession) =
        coroutineScope {
            helperRunning = true
            val detector = CloseDetector()
            var watched = emptySet<String>()
            val events =
                launch {
                    session.events.collect { event ->
                        queue(detector.onEvent(event))
                        RunningEmulators.packages = detector.running()
                    }
                }
            val ticker =
                launch {
                    while (isActive) {
                        val wanted = graph.settings.read().watched
                        if (wanted != watched && tell(session, wanted)) watched = wanted
                        queue(detector.onTick(System.currentTimeMillis()))
                        delay(TICK_MS)
                    }
                }
            session.awaitGone()
            events.cancel()
            ticker.cancel()
            session.close()
        }

    private suspend fun tell(
        session: HelperSession,
        packages: Set<String>,
    ): Boolean =
        try {
            session.call { Watch(it, packages.toList()) }
            true
        } catch (_: HelperGone) {
            false
        }

    private fun queue(closed: List<String>) {
        val settings = graph.settings.read()
        closed.filter { settings.backsUp(it) }.forEach { SyncEmulatorWorker.enqueue(this, it) }
    }

    private suspend fun keepStatus() {
        while (currentCoroutineContext().isActive) {
            val summary = StatusModel.summary(statusInput())
            if (summary != shown) {
                graph.notifier.showStatus(summary)
                shown = summary
            }
            delay(TICK_MS)
        }
    }

    private fun statusInput(): StatusInput {
        val settings = graph.settings.read()
        val work = WorkManager.getInstance(this).getWorkInfosByTag(SyncEmulatorWorker.TAG).get()
        val uploading =
            work
                .filter { it.state == WorkInfo.State.RUNNING }
                .flatMap { info ->
                    info.tags.filter { it.startsWith(PACKAGE_TAG) }.map { graph.nameOf(it.removePrefix(PACKAGE_TAG)) }
                }.distinct()
        return StatusInput(
            helperRunning = helperRunning,
            signedOut = settings.signedOut,
            uploading = uploading,
            waiting = work.count { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0 },
            needsAnswer = graph.pending.read().count,
            anythingUploaded =
                graph.records
                    .read()
                    .games.values
                    .any { it.uploadedAtMs != null },
        )
    }

    companion object {
        private const val TICK_MS = 5_000L
        private const val RECONNECT_MS = 10_000L
        private val PACKAGE_TAG = SyncEmulatorWorker.tag("")

        /** Starts the service when the ongoing notification is on and backing up has started. */
        fun startIfWanted(context: Context) {
            val settings = SyncGraph.get(context).settings.read()
            if (settings.notification != NotificationMode.ALWAYS || !settings.backupStarted) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, SyncStatusService::class.java))
            } catch (_: IllegalStateException) {
                // Android refuses to start it from the background; the next time the app opens starts it.
            }
        }
    }
}
