package io.github.theprismsystem.savehalla.start

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.work.StartHelperWorker

/** Starts the helper once the player has unlocked the device after a boot. */
@DeviceOnly
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && START_AT_BOOT) StartHelperWorker.enqueue(context)
    }

    private companion object {
        // Becomes the "Start at boot" setting with the settings store.
        const val START_AT_BOOT = true
    }
}
