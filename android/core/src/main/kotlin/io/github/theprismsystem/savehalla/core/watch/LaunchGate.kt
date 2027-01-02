package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent

/**
 * Decides which starting emulators the helper holds, and for how long. A cold start is held once
 * its process has attached. A warm start is an activity created in a process that had counted as
 * closed, and is held too. A hold the app hasn't acknowledged ends after [answerMs]. Any hold ends
 * after [limitMs].
 */
class LaunchGate(
    private val answerMs: Long = 3_000,
    private val limitMs: Long = HoldTime.LONG.limitMs,
) {
    companion object {
        /** A start read from the log later than this has run too long to be held before it loads its save. */
        private const val FRESH_MS = 2_000L
    }

    data class Hold(
        val pkg: String,
        val pid: Int,
        val atMs: Long,
        val acked: Boolean = false,
        /** The process ran before, and may still have the old save in memory. */
        val warm: Boolean = false,
    )

    private val holds = LinkedHashMap<Int, Hold>()

    /**
     * The hold [event] starts, if any. One read late at [nowMs] starts none. Nor does a main process that starts while
     * another one of its package is [inUse], as Android can start it again under a game. A death ends its process's
     * hold.
     */
    fun onEvent(
        event: HelperEvent,
        hold: Set<String>,
        closed: Set<String>,
        nowMs: Long,
        inUse: () -> Boolean = { false },
    ): Hold? {
        if (event.type == EventType.DIED) holds.remove(event.pid)
        val starts =
            event.pkg in hold &&
                event.pid !in holds &&
                nowMs - event.atMs <= FRESH_MS &&
                when (event.type) {
                    EventType.BOUND -> !inUse()
                    EventType.CREATED -> event.pkg in closed
                    else -> false
                }
        if (!starts) return null
        return Hold(event.pkg, event.pid, event.atMs, warm = event.type == EventType.CREATED).also {
            holds[event.pid] =
                it
        }
    }

    /** Marks the hold acknowledged. False when there is no such hold. */
    fun ack(
        pkg: String,
        pid: Int,
    ): Boolean {
        val held = holds[pid]?.takeIf { it.pkg == pkg } ?: return false
        holds[pid] = held.copy(acked = true)
        return true
    }

    /** Ends the hold and returns it, or null when there is no such hold. */
    fun release(
        pkg: String,
        pid: Int,
    ): Hold? = holds[pid]?.takeIf { it.pkg == pkg }?.also { holds.remove(pid) }

    /** Ends and returns every hold, for a helper that is about to stop. */
    fun releaseAll(): List<Hold> = holds.values.toList().also { holds.clear() }

    /** Ends and returns the holds whose time is up at [nowMs]. */
    fun due(nowMs: Long): List<Hold> {
        val ended = holds.values.filter { nowMs - it.atMs >= if (it.acked) limitMs else answerMs }
        ended.forEach { holds.remove(it.pid) }
        return ended
    }
}
