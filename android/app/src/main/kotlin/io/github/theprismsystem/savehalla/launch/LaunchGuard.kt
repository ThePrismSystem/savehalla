package io.github.theprismsystem.savehalla.launch

import android.content.Context
import android.provider.Settings
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.helper.AllowOverlay
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.helper.seesBesides
import io.github.theprismsystem.savehalla.core.launch.LaunchAnswer
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.holding
import io.github.theprismsystem.savehalla.core.launch.mayOfferPull
import io.github.theprismsystem.savehalla.core.library.LongReads
import io.github.theprismsystem.savehalla.core.match.CatalogSync
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.status.Attention
import io.github.theprismsystem.savehalla.core.status.AttentionKind
import io.github.theprismsystem.savehalla.core.status.attention
import io.github.theprismsystem.savehalla.core.sync.Conflicts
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
import io.github.theprismsystem.savehalla.work.lockKeys
import io.github.theprismsystem.savehalla.work.sharing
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
    /** Answers the hold that [event] tells of. */
    suspend fun onHeld(
        session: HelperSession,
        event: HelperEvent,
    ) {
        val settings = graph.settings.read()
        val held = Held(session, event)
        val pkg = held.pkg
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
        graph.locks.aloneWithin(graph.lockKeys(held.pkg), LOCK_WAIT_MS) {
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
                    // A game this device has no save of yet can have one in RomM since the last sync.
                    CatalogSync(client, graph.catalog).refreshSaved(states = false)
                    tools.sync
                        .glance(pkg, tools.access)
                        .also { looked -> looked.problem?.let { Log.w(TAG, "The launch check of $pkg left out: $it") } }
                        .seen
                        .also { found ->
                            seen = found
                            // Whatever RomM answers, a save the game makes now is not a change to the old one.
                            found.forEach { graph.records.noteMissing(pkg, it.targets, it.plan) }
                        }
                },
                settings = graph.syncSettings,
                log = { Log.i(TAG, it) },
            )
        val decision = LongReads.pausedFor { check.check(held.pkg, deviceId) }
        val glances = seen
        if (decision is LaunchDecision.Offer) {
            val shown = ui(decision, held.pkg)
            if (mayOffer(held)) {
                val outcomes =
                    LaunchPrompt(LaunchPopup(context), graph.records).ask(held, decision, shown) { game ->
                        val path = game.target.game.path
                        val glance = checkNotNull(glances.holding(path))
                        // A pull stops before writing once the helper has let, or is about to let, the emulator run.
                        val pass =
                            glance.run.pullPass(tools.access) {
                                held.isStillHeld(System.currentTimeMillis()) && !runsBesides(held)
                            }
                        tools.puller.pullSave(pass, game.target, game.remote, SaveFiles(game.local), game.conflict)
                    }
                if (outcomes.any { it.second == PullOutcome.SignedOut }) graph.account.markSignedOut()
                val told = outcomes.attention { shown.games.getOrNull(decision.games.indexOf(it))?.title }
                graph.notifier.attention(told)
            } else {
                // Nothing to pull now: RomM's saves wait as conflicts, and the player hears of them.
                LaunchAnswer(graph.records, held.pkg).leave(decision)
                decision.games.zip(shown.games).forEach { (game, ui) ->
                    val path = game.target.game.path
                    graph.notifier.attention(listOf(Attention(AttentionKind.NEWER_IN_ROMM, ui.title, about = path)))
                }
            }
        }
    }

    private suspend fun mayOffer(held: Held): Boolean =
        mayOfferPull(
            held.warm,
            running = { runsBesides(held) },
            canShow = { overlayAllowed(held.session) },
        )

    /** Whether another process of the held emulator runs, such as that of its game, or an emulator with its folder. */
    private suspend fun runsBesides(held: Held): Boolean = held.session.seesBesides(held.pid, graph.sharing(held.pkg))

    private fun ui(
        offer: LaunchDecision.Offer,
        pkg: String,
    ): LaunchUi {
        val catalog = graph.catalog.read().catalog()
        val records = graph.records.read()
        return LaunchUi(
            offer.games.map { game ->
                val path = game.target.game.path
                val played = Conflicts.playedHere(records, game.target.romId, game.remote.updatedAt, pkg)
                LaunchGameUi(
                    gameTitle(catalog.byId(game.target.romId), path),
                    game.hereMs,
                    played?.atMs ?: game.remote.played?.atMs ?: RommTime.epochMs(game.remote.updatedAt),
                    game.conflict,
                    played?.let { graph.nameOf(it.pkg) } ?: game.remote.played?.emulator,
                    game.remote.originDeviceName.takeIf { played == null },
                    game.isOnSharedCard,
                )
            },
            graph.settings.read().keepBackups,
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
