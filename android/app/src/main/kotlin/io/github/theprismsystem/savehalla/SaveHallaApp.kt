package io.github.theprismsystem.savehalla

import android.app.Application
import io.github.theprismsystem.savehalla.service.Notifier
import io.github.theprismsystem.savehalla.update.UpdateWorker
import io.github.theprismsystem.savehalla.work.PeriodicCheckWorker
import io.github.theprismsystem.savehalla.work.tryAgainOnNewNetworks

@DeviceOnly
class SaveHallaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Building the graph reads every definition, so this start leaves it to whatever needs it first,
        // off the main thread when that's the launch hold.
        Notifier(this).createChannels()
        PeriodicCheckWorker.schedule(this)
        UpdateWorker.schedule(this)
        tryAgainOnNewNetworks(this)
    }
}
