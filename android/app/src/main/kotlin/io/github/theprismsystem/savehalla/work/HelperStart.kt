package io.github.theprismsystem.savehalla.work

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.HelloOk
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.settings.watchRequest
import io.github.theprismsystem.savehalla.core.start.StartFile
import io.github.theprismsystem.savehalla.start.LaunchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.getAndUpdate

/**
 * Makes sure the helper runs, started the player's chosen way when it has to be, or by [starter]. [byPlayer] is
 * for a start that the player asked for just now.
 */
@DeviceOnly
internal suspend fun SyncGraph.ensureHelper(
    scope: CoroutineScope,
    pkg: String? = null,
    byPlayer: Boolean = false,
    starter: String? = null,
): LaunchResult =
    launcher(scope, pkg).ensureRunning(starter ?: settings.read().starter, byPlayer).also {
        noteStart(it, byPlayer)
        if (it is LaunchResult.Running) catchUp(scope, it.hello)
    }

/**
 * Keeps what became of a start for the screens, and for the status service, which then knows whether to try again.
 * A start file that worked is the player's way from now on, so the helper also gets its line at boot.
 */
@DeviceOnly
internal fun SyncGraph.noteStart(
    launched: LaunchResult,
    byPlayer: Boolean = false,
) {
    val before = helperProblem.getAndUpdate { launched.problemAfter(it, byPlayer) }
    helperRunning.value = launched is LaunchResult.Running
    if (launched is LaunchResult.Running) helperTold.value = null
    if (launched.provesStartFile(before) && settings.read().starter != StartFile.STARTER) {
        settings.update { it.copy(starter = StartFile.STARTER) }
        tellHelper()
    }
}

/** Tells the player why the helper doesn't run, unless they know. */
@DeviceOnly
internal fun SyncGraph.tellProblem(byPlayer: Boolean = false) {
    val problem = helperProblem.value ?: return
    if (problem.isNews(helperTold.getAndUpdate { problem }, byPlayer)) notifier.helperStopped(problem)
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

/** [ensureHelper], telling the player what to do when the helper doesn't run. */
@DeviceOnly
internal suspend fun SyncGraph.startHelper(
    scope: CoroutineScope,
    pkg: String? = null,
    byPlayer: Boolean = false,
    starter: String? = null,
): LaunchResult = ensureHelper(scope, pkg, byPlayer, starter).also { tellProblem(byPlayer) }

/** [startHelper] for a check nobody waits for. After a refusal it only looks for a running helper. */
@DeviceOnly
internal suspend fun SyncGraph.startForCheck(
    scope: CoroutineScope,
    pkg: String,
): LaunchResult =
    if (helperProblem.value == LaunchResult.Denied) {
        launcher(scope, pkg).attach()?.also(::noteStart) ?: LaunchResult.Denied
    } else {
        startHelper(scope, pkg)
    }
