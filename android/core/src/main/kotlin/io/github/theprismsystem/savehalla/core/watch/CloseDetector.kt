package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent

/**
 * Decides when an emulator has closed: when its last process dies, or once it has spent
 * [backgroundMs] in the background. A package closed from the background is reported once more when its
 * last process dies, or the helper finds that it ended though a process stays. Other than that it is
 * reported once, until it starts or comes back to the front.
 */
class CloseDetector(
    private val backgroundMs: Long = 30_000,
) {
    private class Watched {
        val pids = HashSet<Int>()
        var pausedAt: Long? = null
        var closed = false

        /** When an activity or one of its processes last ended, until it starts again or is found to have ended. */
        var destroyedAt = NEVER
    }

    private val packages = HashMap<String, Watched>()

    fun onEvent(event: HelperEvent): List<String> {
        val state = packages.getOrPut(event.pkg) { Watched() }
        return when (event.type) {
            EventType.STARTED, EventType.RESUMED -> {
                state.pids += event.pid
                state.pausedAt = null
                state.closed = false
                state.destroyedAt = NEVER
                emptyList()
            }
            EventType.PAUSED -> {
                if (!state.closed) state.pausedAt = event.atMs
                emptyList()
            }
            EventType.DIED -> {
                val wasAlive = state.pids.remove(event.pid)
                // What remains can be a process that Android started anew, without the game.
                if (wasAlive && state.pids.isNotEmpty()) state.destroyedAt = event.atMs
                when {
                    state.pids.isNotEmpty() -> emptyList()
                    // What it wrote as it ended, and what waited for its end, still have to sync.
                    state.closed && wasAlive -> listOf(event.pkg)
                    else -> close(event.pkg, state)
                }
            }
            EventType.DESTROYED -> {
                state.destroyedAt = event.atMs
                emptyList()
            }
            EventType.ENDED -> {
                state.destroyedAt = NEVER
                state.pausedAt = null
                state.closed = true
                listOf(event.pkg)
            }
            EventType.BOUND, EventType.CREATED, EventType.HELD, EventType.RELEASED -> emptyList()
        }
    }

    /** Packages reported closed that haven't started or come back to the front since. */
    fun closed(): Set<String> = packages.filterValues { it.closed }.keys.toSet()

    /** Packages with a process alive, as far as the events tell. */
    fun running(): Set<String> = packages.filterValues { it.pids.isNotEmpty() }.keys.toSet()

    /** The processes alive of each package in [running]. */
    fun processes(): Map<String, Set<Int>> =
        packages.filterValues { it.pids.isNotEmpty() }.mapValues { (_, state) -> state.pids.toSet() }

    /**
     * The processes of each package that lost an activity or another process a short time ago, and may have ended
     * with it. Android takes a moment to let go of them, and another activity of the app can still be there. The
     * first seconds are left out, as the emulator can still write its save then.
     */
    fun ending(nowMs: Long): Map<String, Set<Int>> =
        processes().filterKeys { nowMs - packages.getValue(it).destroyedAt in SETTLED_MS until ENDING_MS }

    /** The packages that lost an activity or a process so short ago that they can still write their save. */
    fun settling(nowMs: Long): Set<String> =
        processes().filterKeys { nowMs - packages.getValue(it).destroyedAt in 0 until SETTLED_MS }.keys

    /**
     * Events that bring a client connecting now to where this detector is for [pkgs]: each running
     * emulator's processes, and when it went to the background. One already reported closed is left out.
     */
    fun replay(
        pkgs: Set<String>,
        nowMs: Long,
    ): List<HelperEvent> =
        packages
            .filter { (pkg, state) -> pkg in pkgs && state.pids.isNotEmpty() && !state.closed }
            .flatMap { (pkg, state) ->
                val started = state.pids.sorted().map { HelperEvent(EventType.STARTED, pkg, it, nowMs) }
                val paused = state.pausedAt?.let { HelperEvent(EventType.PAUSED, pkg, started.first().pid, it) }
                started + listOfNotNull(paused)
            }

    fun onTick(nowMs: Long): List<String> =
        packages.flatMap { (pkg, state) ->
            val pausedAt = state.pausedAt
            if (pausedAt != null && nowMs - pausedAt >= backgroundMs) close(pkg, state) else emptyList()
        }

    private fun close(
        pkg: String,
        state: Watched,
    ): List<String> {
        state.pausedAt = null
        if (state.closed) return emptyList()
        state.closed = true
        return listOf(pkg)
    }

    private companion object {
        const val SETTLED_MS = 5_000L
        const val ENDING_MS = 120_000L

        /** Long ago, with room to count from it. */
        const val NEVER = Long.MIN_VALUE / 2
    }
}
