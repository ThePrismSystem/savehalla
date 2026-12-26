package io.github.theprismsystem.savehalla.launch

import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.helper.Ack
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.helper.HelperSession
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.helper.Ok
import io.github.theprismsystem.savehalla.core.helper.Resume
import io.github.theprismsystem.savehalla.core.launch.LaunchAnswer
import io.github.theprismsystem.savehalla.core.launch.LaunchDecision
import io.github.theprismsystem.savehalla.core.launch.LaunchOffer
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import io.github.theprismsystem.savehalla.core.sync.Choice
import io.github.theprismsystem.savehalla.core.sync.PullOutcome
import io.github.theprismsystem.savehalla.ui.launch.LaunchUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A starting emulator's process the helper holds since [atMs], and the session that can let it run.
 * [released] turns true once the helper has let it run, after which nothing may write its saves.
 */
@DeviceOnly
class Held(
    val session: HelperSession,
    val pkg: String,
    val pid: Int,
    val atMs: Long,
) {
    @Volatile
    var released = false
        private set

    fun markReleased() {
        released = true
    }

    /** Tells the helper the app is asking the player, so the hold lasts up to its limit. */
    suspend fun ack(): Boolean =
        try {
            session.call { Ack(it, pkg, pid) }.first is Ok
        } catch (_: HelperUnavailable) {
            false
        }

    /** Lets the process run. */
    suspend fun resume() {
        try {
            session.call { Resume(it, pkg, pid) }
        } catch (_: HelperUnavailable) {
            // A helper that's gone has let every held process run.
        }
    }

    /** Whether a pull may start writing its save at [nowMs]: before the helper lets the emulator run. */
    fun mayWrite(nowMs: Long): Boolean = !released && LaunchAnswer.mayWrite(atMs, nowMs)
}

/**
 * Asks over a held emulator whether to use RomM's newer saves. A pulls them. B keeps this device's
 * for the next sync to upload. Either way the emulator runs again.
 *
 * The popup waits [answerMs] at most, and never so long that it leaves the pull too little of the
 * helper's hold. Without an answer, or if the helper lets the emulator run first, the popup closes
 * and the emulator runs. The offers then wait on the status screen as conflicts. So does any pull
 * that didn't come down.
 */
@DeviceOnly
class LaunchPrompt(
    private val popup: LaunchPopup,
    private val records: JsonFileStore<SyncRecords>,
    private val answerMs: Long = ANSWER_MS,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What became of each pull A asked for. Empty for B or no answer. */
    suspend fun ask(
        held: Held,
        offer: LaunchDecision.Offer,
        shown: LaunchUi,
        pull: suspend (LaunchOffer) -> PullOutcome,
    ): List<Pair<LaunchOffer, PullOutcome>> =
        coroutineScope {
            // Watched through the answer and the pulls alike: once the emulator runs, nothing is written.
            val released =
                async(start = CoroutineStart.UNDISPATCHED) {
                    held.session.events
                        .firstOrNull { it.type == EventType.RELEASED && it.pid == held.pid }
                        ?.also { held.markReleased() }
                }
            try {
                val window = minOf(answerMs, LaunchAnswer.answerWindowMs(held.atMs, now()))
                val choice = if (window > 0) answer(shown, window, released) else null
                LaunchAnswer(
                    records,
                    held.pkg,
                ).act(choice, offer, { !held.mayWrite(now()) }, pull)
            } finally {
                released.cancel()
                // Whatever happened, the emulator runs: a pull that failed leaves this device's save.
                withContext(NonCancellable) { held.resume() }
            }
        }

    /** The player's choice, or null when none came in [windowMs] or the helper let the emulator run. */
    private suspend fun answer(
        shown: LaunchUi,
        windowMs: Long,
        released: Deferred<HelperEvent?>,
    ): Choice? {
        val answer = CompletableDeferred<Choice>()
        return try {
            withContext(Dispatchers.Main) { popup.show(shown) { answer.complete(it) } }
            withTimeoutOrNull(windowMs) {
                select {
                    answer.onAwait { it }
                    released.onAwait { null }
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main) { popup.dismiss() }
        }
    }

    companion object {
        /** Well inside the helper's one-minute hold and the wake receiver's 55 seconds. */
        const val ANSWER_MS = 45_000L
    }
}
