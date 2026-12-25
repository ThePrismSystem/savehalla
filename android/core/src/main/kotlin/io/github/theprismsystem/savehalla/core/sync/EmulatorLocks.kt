package io.github.theprismsystem.savehalla.core.sync

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Lets one sync, launch pull or restore of an emulator's saves run at a time: each decides from the
 * files as it found them, so two at once would write over each other.
 */
class EmulatorLocks {
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Held through [withAllIdle], so no emulator's first work starts beside it. */
    private val gate = Mutex()

    private suspend fun lockOf(pkg: String): Mutex = gate.withLock { locks.computeIfAbsent(pkg) { Mutex() } }

    /** [block] once nothing else works on [pkg]'s saves. */
    suspend fun <T> alone(
        pkg: String,
        block: suspend () -> T,
    ): T = lockOf(pkg).withLock { block() }

    /** As [alone], or null when that takes longer than [waitMs]. */
    suspend fun <T : Any> aloneWithin(
        pkg: String,
        waitMs: Long,
        block: suspend () -> T,
    ): T? {
        val lock = withTimeoutOrNull(waitMs + POLL_MS) { lockOf(pkg) }
        return if (lock != null && lock.lockedWithin(waitMs)) {
            try {
                block()
            } finally {
                lock.unlock()
            }
        } else {
            null
        }
    }

    /** Polls, as a wait cut off by a timeout could end holding the lock. */
    private suspend fun Mutex.lockedWithin(waitMs: Long): Boolean {
        var waited = 0L
        var locked = tryLock()
        while (!locked && waited < waitMs) {
            delay(POLL_MS)
            waited += POLL_MS
            locked = tryLock()
        }
        return locked
    }

    /** [block] once no emulator's saves are being worked on. */
    suspend fun <T> withAllIdle(block: suspend () -> T): T =
        gate.withLock { holding(locks.toSortedMap().values.toList(), block) }

    private suspend fun <T> holding(
        rest: List<Mutex>,
        block: suspend () -> T,
    ): T = if (rest.isEmpty()) block() else rest.first().withLock { holding(rest.drop(1), block) }

    private companion object {
        const val POLL_MS = 50L
    }
}
