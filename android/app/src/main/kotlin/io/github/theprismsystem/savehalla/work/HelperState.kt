package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.start.running
import kotlinx.coroutines.CoroutineScope

/** The running helper's greeting, or null when none runs. Notes which it is, as the Status screen shows it. */
@DeviceOnly
internal suspend fun SyncGraph.askHelper(scope: CoroutineScope): HelloOk? =
    launcher(scope).running().also { helperRunning.value = it != null }
