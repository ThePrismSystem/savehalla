package io.github.theprismsystem.savehalla.work

import android.content.Context
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.status.Unsettled
import io.github.theprismsystem.savehalla.service.clearSettled

/** Takes away the notifications whose problem is solved by now. */
@DeviceOnly
fun SyncGraph.clearSettled(context: Context) =
    context.clearSettled {
        Unsettled(
            settings.read(),
            records.read(),
            pending.read().askingFor(settings.read().watched),
            helperRunning.value,
            shared.read(),
        )
    }
