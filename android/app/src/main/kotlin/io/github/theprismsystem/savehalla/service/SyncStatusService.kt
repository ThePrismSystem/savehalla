package io.github.theprismsystem.savehalla.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.helper.Watch
import io.github.theprismsystem.savehalla.core.helper.refusal
import io.github.theprismsystem.savehalla.core.settings.NotificationMode
import io.github.theprismsystem.savehalla.core.settings.watchRequest
import io.github.theprismsystem.savehalla.core.start.StartBackoff
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.StatusModel
import io.github.theprismsystem.savehalla.core.status.Summary
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.watch.CloseDetector
import io.github.theprismsystem.savehalla.launch.LaunchGuard
import io.github.theprismsystem.savehalla.start.LaunchResult
import io.github.theprismsystem.savehalla.work.PutBackWorker
import io.github.theprismsystem.savehalla.work.ShareSavesWorker
import io.github.theprismsystem.savehalla.work.SyncEmulatorWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import io.github.theprismsystem.savehalla.work.catchUp
import io.github.theprismsystem.savehalla.work.clearSettled
import io.github.theprismsystem.savehalla.work.ensureHelper
import io.github.theprismsystem.savehalla.work.noteStart
import io.github.theprismsystem.savehalla.work.waitsForPlayer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Keeps a connection to the root helper while the ongoing notification is on. It sees emulators
 * close, queues their uploads, and keeps the notification's one line up to date.
 */
@DeviceOnly
class SyncStatusService : Service() {
    private val scope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO +
                CoroutineExceptionHandler { _, e -> Log.e(TAG, "Status service: ${e.forLog()}") },
        )
    private val graph by lazy { SyncGraph.get(this) }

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
        val starts = StartBackoff()
        while (currentCoroutineContext().isActive) {
            runCatching {
                // One the player started shows up at once, but running the root command again waits longer each time.
                // After a refusal the player has to act first, and asking again could show over a game.
                val waits = graph.helperProblem.value?.waitsForPlayer() == true
                val start = !waits && starts.isDue(SystemClock.elapsedRealtime())
                val launched = if (start) graph.ensureHelper(scope) else graph.launcher(scope).attach()
                if (launched is LaunchResult.Running) {
                    starts.worked()
                    graph.noteStart(launched)
                    // One the player started from the firmware's menu.
                    graph.catchUp(scope, launched.hello)
                    follow(launched.session)
                } else if (start) {
                    starts.failed(SystemClock.elapsedRealtime())
                }
            }.onFailure { e ->
                if (e !is Exception || e is CancellationException) throw e
                Log.w(TAG, "Lost the helper; connecting again: ${e.forLog()}")
            }
            graph.helperRunning.value = false
            delay(RECONNECT_MS)
        }
    }

    /** Feeds the helper's events to a close detector until the helper hangs up. */
    private suspend fun follow(session: HelperSession) =
        coroutineScope {
            graph.helperRunning.value = true
            val detector = CloseDetector()
            val guard = LaunchGuard(this@SyncStatusService, graph)
            var told: Watch? = null
            var refused: String? = null
            val events =
                // Collecting before the watch goes out, which the helper answers with what's already running.
                launch(start = CoroutineStart.UNDISPATCHED) {
                    session.events.collect { event ->
                        if (event.type ==
                            EventType.HELD
                        ) {
                            launch { guard.onHeld(session, event) }
                        }
                        queue(detector.onEvent(event))
                        RunningEmulators.packages = detector.running()
                    }
                }
            val ticker =
                launch {
                    while (isActive) {
                        val settings = graph.settings.read()
                        val wanted = settings.watchRequest(0, graph.definitions)
                        if (wanted != told) {
                            val refusal = tell(session, wanted)
                            if (refusal == null) told = wanted
                            // Asked again at each tick, but the player hears of it once.
                            if (refusal != null && refusal != refused) {
                                graph.notifier.attention(AttentionKind.HELPER_REFUSED, null, refusal)
                            }
                            refused = refusal
                        }
                        queue(detector.onTick(System.currentTimeMillis()))
                        delay(TICK_MS)
                    }
                }
            try {
                session.awaitGone()
            } finally {
                // Also when the service stops: an open session would keep the helper from waking the app.
                events.cancel()
                ticker.cancel()
                session.close()
            }
        }

    /** Tells the helper what to watch and what to hold as it starts. Null once it did, else why not. */
    private suspend fun tell(
        session: HelperSession,
        wanted: Watch,
    ): String? =
        try {
            session.call { wanted.copy(id = it) }.first.refusal()
        } catch (e: HelperUnavailable) {
            e.message
        }

    private fun queue(closed: List<String>) {
        if (closed.isEmpty()) return
        // Also for one that doesn't sync now, as while signed out.
        PutBackWorker.enqueue(this)
        val settings = graph.settings.read()
        closed.filter { settings.backsUp(it) }.forEach {
            SyncEmulatorWorker.enqueue(this, it)
            ShareSavesWorker.enqueueOffline(this, it)
        }
    }

    /** Keeps the ongoing notification's line true, also after a store couldn't be read. */
    private suspend fun keepStatus() {
        while (currentCoroutineContext().isActive) {
            runCatching { followStatus() }.onFailure { e ->
                if (e !is Exception || e is CancellationException) throw e
                Log.w(TAG, "Couldn't read the status; trying again: ${e.forLog()}")
            }
            delay(RECONNECT_MS)
        }
    }

    private suspend fun followStatus() {
        val ticks = flow { while (true) emit(Unit).also { delay(TICK_MS) } }
        val syncs = WorkManager.getInstance(this).getWorkInfosByTagFlow(SyncEmulatorWorker.TAG)
        combine(syncs, ticks) { jobs, _ ->
            graph.clearSettled(this)
            StatusModel.summary(graph.statusInput(jobs))
        }.distinctUntilChanged()
            .collect(graph.notifier::showStatus)
    }

    companion object {
        private const val TAG = "SaveHalla"
        private const val TICK_MS = 5_000L
        private const val RECONNECT_MS = 10_000L

        fun stop(context: Context) {
            context.stopService(Intent(context, SyncStatusService::class.java))
        }

        /** Starts the service when the ongoing notification is on and backing up has started. */
        fun startIfWanted(context: Context) {
            val settings = SyncGraph.get(context).settings.read()
            if (settings.notification != NotificationMode.ALWAYS || !settings.backupStarted) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, SyncStatusService::class.java))
            } catch (_: IllegalStateException) {
                // Android refuses to start it from the background. The app starts it the next time
                // it opens.
            }
        }
    }
}
