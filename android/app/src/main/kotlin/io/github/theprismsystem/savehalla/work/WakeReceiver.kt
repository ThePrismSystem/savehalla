package io.github.theprismsystem.savehalla.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.helper.HelperNames
import io.github.theprismsystem.savehalla.launch.LaunchGuard
import io.github.theprismsystem.savehalla.start.LaunchResult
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
            HelperNames.WAKE_ACTION -> SyncEmulatorWorker.enqueue(context, pkg)
            HelperNames.HOLD_ACTION -> held(context, pkg, intent.getIntExtra(HelperNames.WAKE_PID_EXTRA, -1))
        }
    }

    /** Connects to the helper and answers the hold, within the time Android gives a receiver. */
    private fun held(
        context: Context,
        pkg: String,
        pid: Int,
    ) {
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                withTimeoutOrNull(LIMIT_MS) {
                    val graph = SyncGraph.get(context)
                    val launched = graph.launcher(scope).ensureRunning(graph.settings.read().starter)
                    if (launched is LaunchResult.Running) {
                        try {
                            LaunchGuard(graph).onHeld(launched.session, pkg, pid)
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
        const val LIMIT_MS = 8_000L
    }
}
