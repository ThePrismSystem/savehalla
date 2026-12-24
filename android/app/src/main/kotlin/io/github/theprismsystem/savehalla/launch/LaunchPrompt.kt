package io.github.theprismsystem.savehalla.launch

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperGone
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.Resume
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.Conflict
import io.github.theprismsystem.savehalla.core.sync.Conflicts
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.ui.launch.LaunchUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A starting emulator's process the helper holds, and the session that can let it run. */
@DeviceOnly
class Held(
    val session: HelperSession,
    val pkg: String,
    val pid: Int,
)

/**
 * Asks over a held emulator whether to use RomM's newer saves. A pulls them, B keeps this device's
 * for the next sync to upload; either way the emulator runs again. Without an answer in [answerMs],
 * or if the helper lets the emulator run first, the popup closes, the emulator runs and the offers
 * wait on the status screen as conflicts.
 */
@DeviceOnly
class LaunchPrompt(
    private val popup: LaunchPopup,
    private val records: JsonFileStore<SyncRecords>,
    private val answerMs: Long = ANSWER_MS,
) {
    suspend fun ask(
        held: Held,
        offer: LaunchDecision.Offer,
        shown: LaunchUi,
        pull: suspend (LaunchOffer) -> PullOutcome,
    ) {
        try {
            act(answer(held, shown), held.pkg, offer, shown, pull)
        } finally {
            // Whatever happened, the emulator runs: a pull that failed leaves this device's save.
            withContext(NonCancellable) { resume(held) }
        }
    }

    private suspend fun act(
        choice: Boolean?,
        pkg: String,
        offer: LaunchDecision.Offer,
        shown: LaunchUi,
        pull: suspend (LaunchOffer) -> PullOutcome,
    ) {
        when (choice) {
            true -> offer.games.forEach { if (pull(it) == PullOutcome.Conflict) conflicted(pkg, it, null) }
            false -> {
                val keys = offer.games.map { Conflicts.key(pkg, it.target.game.path, null) }
                records.update { it.copy(answers = it.answers + keys.associateWith { Choice.KEEP_DEVICE }) }
            }
            null -> offer.games.zip(shown.games) { game, ui -> conflicted(pkg, game, ui.hereMs) }
        }
    }

    /** True for A, false for B, null when no answer came in time or the helper let the emulator run. */
    private suspend fun answer(
        held: Held,
        shown: LaunchUi,
    ): Boolean? =
        coroutineScope {
            val answer = CompletableDeferred<Boolean>()
            val released =
                async(start = CoroutineStart.UNDISPATCHED) {
                    held.session.events.firstOrNull { it.type == EventType.RELEASED && it.pid == held.pid }
                }
            try {
                withContext(Dispatchers.Main) { popup.show(shown) { answer.complete(it) } }
                withTimeoutOrNull(answerMs) {
                    select {
                        answer.onAwait { it }
                        released.onAwait { null }
                    }
                }
            } finally {
                released.cancel()
                withContext(NonCancellable + Dispatchers.Main) { popup.dismiss() }
            }
        }

    private fun conflicted(
        pkg: String,
        game: LaunchOffer,
        changedAtMs: Long?,
    ) {
        val remote = game.remote
        val conflict =
            Conflict(game.target.game.path, game.target.romId, pkg, localChangedAtMs = changedAtMs)
                .withRemote(remote.id, remote.updatedAt, remote.originDeviceId)
        records.update { it.copy(conflicts = it.conflicts + (conflict.key to conflict)) }
    }

    private suspend fun resume(held: Held) {
        try {
            held.session.call { Resume(it, held.pkg, held.pid) }
        } catch (_: HelperGone) {
            // A helper stops only after letting every held process run.
        }
    }

    companion object {
        /** Well inside the helper's one-minute hold and the wake receiver's 55 seconds. */
        const val ANSWER_MS = 45_000L
    }
}
