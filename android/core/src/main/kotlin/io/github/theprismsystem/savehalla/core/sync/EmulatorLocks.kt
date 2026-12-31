package io.github.theprismsystem.savehalla.core.sync

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Lets one sync, launch pull or restore of an emulator's saves run at a time. Each decides from the
 * files as it found them, so two at once would write over each other.
 */
class EmulatorLocks {
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Held through [withAllIdle], so no emulator's first work starts beside it. */
    private val gate = Mutex()

    /** The locks of [keys], always in the same order, so two that share some can't wait for each other. */
    private suspend fun locksOf(keys: Set<String>): List<Mutex> =
        gate.withLock { keys.sorted().map { key -> locks.computeIfAbsent(key) { Mutex() } } }

    /** [block] once nothing else works on the saves of [keys], an emulator's package and save folder. */
    suspend fun <T> alone(
        keys: Set<String>,
        block: suspend () -> T,
    ): T = holding(locksOf(keys), block)

    /** [alone] for one package that shares no folder. */
    suspend fun <T> alone(
        pkg: String,
        block: suspend () -> T,
    ): T = alone(setOf(pkg), block)

    /** As [alone], or null when that takes longer than [waitMs]. */
    suspend fun <T : Any> aloneWithin(
        keys: Set<String>,
        waitMs: Long,
        block: suspend () -> T,
    ): T? {
        val wanted = withTimeoutOrNull(waitMs + POLL_MS) { locksOf(keys) }.orEmpty()
        return if (wanted.isEmpty()) null else heldWithin(wanted, waitMs, block)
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

    /**
     * As [withAllIdle], or null when that takes longer than [waitMs]. New work waits meanwhile, so a long wait
     * for an upload would hold up everything else.
     */
    suspend fun <T : Any> allIdleWithin(
        waitMs: Long,
        block: suspend () -> T?,
    ): T? = gate.withLock { heldWithin(locks.toSortedMap().values.toList(), waitMs, block) }

    private suspend fun <T : Any> heldWithin(
        wanted: List<Mutex>,
        waitMs: Long,
        block: suspend () -> T?,
    ): T? {
        val held = mutableListOf<Mutex>()
        return try {
            while (held.size < wanted.size && wanted[held.size].lockedWithin(waitMs)) held += wanted[held.size]
            if (held.size == wanted.size) block() else null
        } finally {
            held.forEach { it.unlock() }
        }
    }

    private suspend fun <T> holding(
        rest: List<Mutex>,
        block: suspend () -> T,
    ): T = if (rest.isEmpty()) block() else rest.first().withLock { holding(rest.drop(1), block) }

    private companion object {
        const val POLL_MS = 50L
    }
}
