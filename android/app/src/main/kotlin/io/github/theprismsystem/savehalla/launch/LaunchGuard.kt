package io.github.theprismsystem.savehalla.launch

import android.content.Context
import android.provider.Settings
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.gameTitle
import io.github.theprismsystem.savehalla.core.backup.located
import io.github.theprismsystem.savehalla.core.helper.AllowOverlay
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.launch.LaunchAnswer
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.launch.holding
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.PullPass
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.sync.pullPass
import io.github.theprismsystem.savehalla.helper.routedAccess
import io.github.theprismsystem.savehalla.service.AttentionKind
import io.github.theprismsystem.savehalla.sigil.SaveTools
import io.github.theprismsystem.savehalla.ui.launch.LaunchGameUi
import io.github.theprismsystem.savehalla.ui.launch.LaunchUi
import io.github.theprismsystem.savehalla.work.SyncGraph
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Answers the helper's hold of a starting emulator. It acknowledges the hold at once, so connecting
 * from a cold start fits the helper's answer window, then asks RomM. When RomM has a newer save, the
 * launch popup asks the player; otherwise the emulator runs on.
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
        val client = graph.romm()
        val deviceId = settings.deviceId
        val held = Held(session, pkg, pid, atMs)
        when {
            !settings.pullsFor(pkg) || client == null || deviceId == null -> held.resume()
            held.ack() ->
                try {
                    runCatching { look(held, client, deviceId) }.onFailure { e ->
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

    private suspend fun look(
        held: Held,
        client: RommClient,
        deviceId: String,
    ) {
        val access = routedAccess(held.session)
        val sync = graph.emulatorSync(client, SaveTools.collector(held.session))
        var seen: List<LaunchGlance> = emptyList()
        val check =
            LaunchCheck(
                client.sync,
                graph.records::read,
                { sync.glance(it, access).also { g -> seen = g } },
                log = { Log.i(TAG, it) },
            )
        val decision = check.check(held.pkg, deviceId)
        val glances = seen
        if (decision is LaunchDecision.Offer) {
            val offer = decision.changedHere(glances)
            val shown = ui(offer)
            if (overlayAllowed(held.session)) {
                val puller = graph.pullRunner(client, held.session, held.pkg)
                val outcomes =
                    LaunchPrompt(LaunchPopup(context), graph.records).ask(held, offer, shown) { game ->
                        val path = game.target.game.path
                        val glance = checkNotNull(glances.holding(path))
                        // A pull stops before writing once the helper has let, or is about to let, the emulator run.
                        val pass =
                            glance.run.pullPass(access).let {
                                PullPass(it.run, it.access) { held.mayWrite(System.currentTimeMillis()) }
                            }
                        puller.pullSave(pass, game.target, game.remote, glance.plan.located(path), game.conflict)
                    }
                tell(outcomes, offer, shown)
            } else {
                // No popup to ask with: RomM's saves wait as conflicts, and the player hears of them.
                LaunchAnswer(graph.records, held.pkg).leave(offer)
                shown.games.forEach { graph.notifier.attention(AttentionKind.NEWER_IN_ROMM, it.title) }
            }
        }
    }

    /** Tells the player of pulls A asked for that didn't come down, which now wait as conflicts. */
    private fun tell(
        outcomes: List<Pair<LaunchOffer, PullOutcome>>,
        offer: LaunchDecision.Offer,
        shown: LaunchUi,
    ) {
        if (outcomes.any { it.second == PullOutcome.SignedOut }) {
            graph.account.markSignedOut()
            graph.notifier.attention(AttentionKind.SIGNED_OUT, null)
        }
        outcomes
            .filter { it.second != PullOutcome.Pulled && it.second != PullOutcome.SignedOut }
            .forEach { (game, _) ->
                val title = shown.games.getOrNull(offer.games.indexOf(game))?.title
                graph.notifier.attention(AttentionKind.CONFLICT, title)
            }
    }

    /** Each offered game with when its save last changed on this device, as the launch glance found it. */
    private fun LaunchDecision.Offer.changedHere(glances: List<LaunchGlance>) =
        copy(
            games =
                games.map { game ->
                    val path = game.target.game.path
                    game.copy(
                        hereMs =
                            glances
                                .holding(path)
                                ?.plan
                                ?.entries
                                ?.get(path)
                                ?.values
                                ?.maxOfOrNull { it.mtimeMs },
                    )
                },
        )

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
            } catch (_: HelperGone) {
                // Without the helper there's no popup; the game starts with this device's save.
            }
        }
        return Settings.canDrawOverlays(context)
    }

    private companion object {
        const val TAG = "SaveHalla"
    }
}
