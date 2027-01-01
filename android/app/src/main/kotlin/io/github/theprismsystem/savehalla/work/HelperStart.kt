package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.settings.watchRequest
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.CoroutineScope

/** Makes sure the helper runs, started the player's chosen way when it has to be. */
@DeviceOnly
internal suspend fun SyncGraph.ensureHelper(
    scope: CoroutineScope,
    pkg: String? = null,
): LaunchResult =
    launcher(scope, pkg).ensureRunning(settings.read().starter).also {
        if (it is LaunchResult.Running) catchUp(scope, it.hello)
    }

/**
 * Tells a helper that started since the last one was told what to watch and hold, and queues a check of
 * each watched emulator without a sync still to finish, for the closes nobody saw. This uses a connection of
 * its own: the helper sends the events to the client that watches and doesn't wake the app then.
 */
@DeviceOnly
internal suspend fun SyncGraph.catchUp(
    scope: CoroutineScope,
    hello: HelloOk,
) {
    val isNew = times.read().helperStartedMs != hello.startedAtMs
    val session = if (isNew) launcher(scope).attach()?.session else null
    if (session != null && tellWatch(session)) {
        times.update { it.copy(helperStartedMs = hello.startedAtMs) }
        catchUpAll(settings.read())
    }
}

/** Tells the helper on [session] what to watch and hold, and closes it. False when the helper refused or left. */
@DeviceOnly
private suspend fun SyncGraph.tellWatch(session: HelperSession): Boolean =
    try {
        session.call { settings.read().watchRequest(it, definitions) }.first is Ok
    } catch (_: HelperUnavailable) {
        false
    } finally {
        session.close()
    }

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
