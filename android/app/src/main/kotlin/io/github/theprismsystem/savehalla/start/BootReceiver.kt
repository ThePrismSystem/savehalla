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

/** Starts the helper once the player has unlocked the device after a boot. */
@DeviceOnly
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        // Reading the settings is disk work, so it runs off the main thread while the broadcast waits.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (SyncGraph
                        .get(context)
                        .settings
                        .read()
                        .startAtBoot
                ) {
                    StartHelperWorker.enqueue(context)
                    SyncStatusService.startIfWanted(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
