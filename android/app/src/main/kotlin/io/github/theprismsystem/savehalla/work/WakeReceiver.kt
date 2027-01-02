package io.github.theprismsystem.savehalla.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.helper.HelperNames
import io.github.theprismsystem.savehalla.launch.LaunchGuard
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The helper's call when an emulator closes, or is held as it starts, and no app process is
 * listening. Not exported: only root reaches it.
 */
@DeviceOnly
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pkg = intent.getStringExtra(HelperNames.WAKE_PACKAGE_EXTRA) ?: return
        when (intent.action) {
            HelperNames.WAKE_ACTION -> {
                SyncEmulatorWorker.enqueue(context, pkg)
                ShareSavesWorker.enqueueOffline(context, pkg)
                // Reads the records, so off the main thread while the broadcast waits.
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        PutBackWorker.enqueue(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
            HelperNames.HOLD_ACTION -> {
                val pid = intent.getIntExtra(HelperNames.WAKE_PID_EXTRA, -1)
                val atMs = intent.getLongExtra(HelperNames.WAKE_AT_EXTRA, System.currentTimeMillis())
                val warm = intent.getBooleanExtra(HelperNames.WAKE_WARM_EXTRA, false)
                held(context, HelperEvent(EventType.HELD, pkg, pid, atMs, warm))
            }
        }
    }

    /** Connects to the helper and answers the hold, popup included, within the time Android gives a receiver. */
    private fun held(
        context: Context,
        event: HelperEvent,
    ) {
        val pending = goAsync()
        val scope =
            CoroutineScope(
                SupervisorJob() + Dispatchers.IO +
                    CoroutineExceptionHandler { _, e -> Log.e(TAG, "Launch hold: ${e.forLog()}") },
            )
        scope.launch {
            try {
                withTimeoutOrNull(LIMIT_MS) {
                    val graph = SyncGraph.get(context)
                    val launched = graph.ensureHelper(scope)
                    if (launched is LaunchResult.Running) {
                        try {
                            LaunchGuard(context.applicationContext, graph).onHeld(launched.session, event)
                        } finally {
                            launched.session.close()
                        }
                    }
                }
            } finally {
                pending.finish()
                scope.cancel()
            }
        }
    }

    private companion object {
        const val TAG = "SaveHalla"

        // Inside the minute Android gives a background broadcast and the helper's one-minute hold.
        const val LIMIT_MS = 55_000L
    }
}
