package io.github.theprismsystem.savehalla.launch

import android.content.Context
import android.provider.Settings
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.helper.AllowOverlay
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.launch.LaunchAnswer
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.holding
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.attention
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.SaveFiles
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.sync.noteMissing
import io.github.theprismsystem.savehalla.core.sync.pullPass
import io.github.theprismsystem.savehalla.service.attention
import io.github.theprismsystem.savehalla.ui.launch.LaunchGameUi
import io.github.theprismsystem.savehalla.ui.launch.LaunchUi
import io.github.theprismsystem.savehalla.work.EmulatorTools
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Answers the helper's hold of a starting emulator. It acknowledges the hold at once, so connecting
 * from a cold start fits the helper's answer window, then asks RomM. When RomM has a newer save,
 * the launch popup asks the player. Otherwise the emulator runs on.
 */
@DeviceOnly
class LaunchGuard(
    private val context: Context,
    private val graph: SyncGraph,
) {
    /** Answers the hold of [pkg]'s process [pid], which began at [atMs]. */
    suspend fun onHeld(
        session: HelperSession,
        pkg: String,
        pid: Int,
        atMs: Long,
    ) {
        val settings = graph.settings.read()
        val held = Held(session, pkg, pid, atMs)
        when {
            !settings.pullsFor(pkg) || settings.deviceId == null -> held.resume()
            held.ack() ->
                try {
                    runCatching { lookAlone(held) }.onFailure { e ->
                        if (e !is Exception || e is CancellationException) throw e
                        Log.w(TAG, "The launch check of $pkg failed; letting it start: ${e.forLog()}")
                    }
                } finally {
                    withContext(NonCancellable) { held.resume() }
                }
            // The helper already let it run.
            else -> Unit
        }
    }

    /** Looks once no sync or restore works on the same saves. The emulator doesn't wait long for that. */
    private suspend fun lookAlone(held: Held) {
        graph.locks.aloneWithin(held.pkg, LOCK_WAIT_MS) {
            val client = graph.romm()
            val deviceId = graph.settings.read().deviceId
            if (client != null && deviceId != null) {
                coroutineScope {
                    // The held session serves the watch. This one reaches the emulator's folders.
                    graph.launcher(this, held.pkg).attach()?.let { files ->
                        try {
                            look(held, files.session, client, deviceId)
                        } finally {
                            files.session.close()
                        }
                    }
                }
            }
        } ?: Log.i(TAG, "Another sync of ${held.pkg} is under way; letting it start")
    }

    private suspend fun look(
        held: Held,
        files: HelperSession,
        client: RommClient,
        deviceId: String,
    ) {
        val tools = EmulatorTools(graph, client, files, held.pkg)
        var seen: List<LaunchGlance> = emptyList()
        val check =
            LaunchCheck(
                client.sync,
                graph.records::read,
                { pkg ->
                    tools.sync
                        .glance(pkg, tools.access)
                        .seen
                        .also { found ->
                            seen = found
                            // Whatever RomM answers, a save the game makes now is not a change to the old one.
                            found.forEach { graph.records.noteMissing(pkg, it.targets, it.plan) }
                        }
                },
                log = { Log.i(TAG, it) },
            )
        val decision = check.check(held.pkg, deviceId)
        val glances = seen
        if (decision is LaunchDecision.Offer) {
            val shown = ui(decision)
            if (overlayAllowed(held.session)) {
                val outcomes =
                    LaunchPrompt(LaunchPopup(context), graph.records).ask(held, decision, shown) { game ->
                        val path = game.target.game.path
                        val glance = checkNotNull(glances.holding(path))
                        // A pull stops before writing once the helper has let, or is about to let, the emulator run.
                        val pass = glance.run.pullPass(tools.access) { held.mayWrite(System.currentTimeMillis()) }
                        tools.puller.pullSave(pass, game.target, game.remote, SaveFiles(game.local), game.conflict)
                    }
                if (outcomes.any { it.second == PullOutcome.SignedOut }) graph.account.markSignedOut()
                val told = outcomes.attention { shown.games.getOrNull(decision.games.indexOf(it))?.title }
                graph.notifier.attention(told)
            } else {
                // No popup to ask with: RomM's saves wait as conflicts, and the player hears of them.
                LaunchAnswer(graph.records, held.pkg).leave(decision)
                shown.games.forEach { graph.notifier.attention(AttentionKind.NEWER_IN_ROMM, it.title) }
            }
        }
    }

    private fun ui(offer: LaunchDecision.Offer): LaunchUi {
        val catalog = graph.catalog.read().catalog()
        return LaunchUi(
            offer.games.map { game ->
                val path = game.target.game.path
                LaunchGameUi(
                    gameTitle(catalog.byId(game.target.romId), path),
                    game.hereMs,
                    RommTime.epochMs(game.remote.updatedAt),
                    game.conflict,
                )
            },
        )
    }

    /** Asks the helper to let this app draw over others the first time the popup needs to. */
    private suspend fun overlayAllowed(session: HelperSession): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            try {
                session.call { AllowOverlay(it) }
            } catch (_: HelperUnavailable) {
                // Without the helper there's no popup. The game starts with this device's save.
            }
        }
        return Settings.canDrawOverlays(context)
    }

    private companion object {
        const val TAG = "SaveHalla"
        const val LOCK_WAIT_MS = 5_000L
    }
}
