package io.github.theprismsystem.savehalla.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.helper.HelperNames

/** The helper's call when an emulator closes and no app process is listening. Not exported: only root reaches it. */
@DeviceOnly
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pkg = intent.getStringExtra(HelperNames.WAKE_PACKAGE_EXTRA)
        if (intent.action == HelperNames.WAKE_ACTION && pkg != null) SyncEmulatorWorker.enqueue(context, pkg)
    }
}
