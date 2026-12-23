package io.github.theprismsystem.savehalla

import android.app.Application
import io.github.theprismsystem.savehalla.work.PeriodicCheckWorker
import io.github.theprismsystem.savehalla.work.SyncGraph

@DeviceOnly
class SaveHallaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SyncGraph.get(this).notifier.createChannels()
        PeriodicCheckWorker.schedule(this)
    }
}
