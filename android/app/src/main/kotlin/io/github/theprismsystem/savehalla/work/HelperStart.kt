package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.CoroutineScope

/** Makes sure the helper runs, started the player's chosen way when it has to be. */
@DeviceOnly
internal suspend fun SyncGraph.ensureHelper(
    scope: CoroutineScope,
    pkg: String? = null,
): LaunchResult = launcher(scope, pkg).ensureRunning(settings.read().starter)

/** [ensureHelper], noting whether the helper runs and telling the player what to do when it doesn't. */
@DeviceOnly
internal suspend fun SyncGraph.startHelper(
    scope: CoroutineScope,
    pkg: String? = null,
): LaunchResult {
    val launched = ensureHelper(scope, pkg)
    helperRunning.value = launched is LaunchResult.Running
    launched.notice()?.let { (kind, detail) -> notifier.attention(kind, null, detail) }
    return launched
}
