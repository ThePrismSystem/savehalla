package io.github.theprismsystem.savehalla.start

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.service.SyncStatusService
import io.github.theprismsystem.savehalla.work.StartHelperWorker
import io.github.theprismsystem.savehalla.work.SyncGraph

/** Starts the helper once the player has unlocked the device after a boot. */
@DeviceOnly
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED ||
            !SyncGraph
                .get(context)
                .settings
                .read()
                .startAtBoot
        ) {
            return
        }
        StartHelperWorker.enqueue(context)
        SyncStatusService.startIfWanted(context)
    }
}
