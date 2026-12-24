package io.github.theprismsystem.savehalla.launch

import android.content.Context
import android.provider.Settings
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.Ack
import io.github.theprismsystem.savehalla.core.helper.AllowOverlay
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.Resume
import io.github.theprismsystem.savehalla.core.launch.LaunchAnswer
import io.github.theprismsystem.savehalla.core.launch.LaunchCheck
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchGlance
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.launch.holding
import io.github.theprismsystem.savehalla.core.match.RommCatalog
import io.github.theprismsystem.savehalla.core.romm.RommClient
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.sync.LocalRootAccess
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.core.sync.PullPass
import io.github.theprismsystem.savehalla.core.sync.RoutedRootAccess
import io.github.theprismsystem.savehalla.core.sync.forLog
import io.github.theprismsystem.savehalla.core.sync.pullPass
import io.github.theprismsystem.savehalla.helper.HelperRootAccess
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
            !settings.pullsFor(pkg) || client == null || deviceId == null -> resume(held)
            acked(held) ->
                try {
                    runCatching { look(held, client, deviceId) }.onFailure { e ->
                        if (e !is Exception || e is CancellationException) throw e
                        Log.w(TAG, "The launch check of $pkg failed; letting it start: ${e.forLog()}")
                    }
                } finally {
                    withContext(NonCancellable) { resume(held) }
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
        val access = RoutedRootAccess(HelperRootAccess(held.session), LocalRootAccess())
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
            val shown = ui(decision, glances)
            if (overlayAllowed(held.session)) {
                val puller = graph.pullRunner(client, held.session, held.pkg)
                val outcomes =
                    LaunchPrompt(LaunchPopup(context), graph.records).ask(held, decision, shown) { offer ->
                        val path = offer.target.game.path
                        val glance = checkNotNull(glances.holding(path))
                        // A pull stops before writing once the helper has let, or is about to let, the emulator run.
                        val pass =
                            glance.run.pullPass(access).let {
                                PullPass(it.run, it.access) { held.mayWrite(System.currentTimeMillis()) }
                            }
                        val located =
                            glance.plan.entries[path]
                                .orEmpty()
                                .keys
                                .toList()
                        puller.pullSave(pass, offer.target, offer.remote, located, offer.conflict)
                    }
                tell(outcomes, decision, shown)
            } else {
                // No popup to ask with: RomM's saves wait as conflicts, and the player hears of them.
                LaunchAnswer(graph.records, held.pkg).leave(decision, shown.games.map { it.hereMs })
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

    private fun ui(
        offer: LaunchDecision.Offer,
        glances: List<LaunchGlance>,
    ): LaunchUi {
        val catalog = graph.catalog.read().let { RommCatalog(it.roms, it.platforms) }
        return LaunchUi(
            offer.games.map { game ->
                val path = game.target.game.path
                LaunchGameUi(
                    catalog.byId(game.target.romId)?.let { it.name ?: it.fsName }
                        ?: path.substringAfterLast('/').substringBeforeLast('.'),
                    glances
                        .holding(path)
                        ?.plan
                        ?.entries
                        ?.get(path)
                        ?.values
                        ?.maxOfOrNull { it.mtimeMs },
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

    private suspend fun acked(held: Held): Boolean =
        try {
            held.session.call { Ack(it, held.pkg, held.pid) }.first is Ok
        } catch (_: HelperGone) {
            false
        }

    private suspend fun resume(held: Held) {
        try {
            held.session.call { Resume(it, held.pkg, held.pid) }
        } catch (_: HelperGone) {
            // A helper that's gone has let every process run.
        }
    }

    private companion object {
        const val TAG = "SaveHalla"
    }
}
