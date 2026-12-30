package io.github.theprismsystem.savehalla.start

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Starts the helper once the player has unlocked the device after a boot, and after an update of the app. */
@DeviceOnly
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val updated = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!updated && intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // Reading the settings is disk work, so it runs off the main thread while the broadcast waits.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = SyncGraph.get(context).settings.read()
                // After an update the helper is still the old one, or none.
                if (if (updated) settings.backupStarted else settings.startAtBoot) {
                    StartHelperWorker.enqueue(context)
                    SyncStatusService.startIfWanted(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
