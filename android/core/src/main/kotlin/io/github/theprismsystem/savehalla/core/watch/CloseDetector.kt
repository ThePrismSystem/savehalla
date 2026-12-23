package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent

/**
 * Decides when an emulator has closed: when its last process dies, or once it has spent
 * [backgroundMs] in the background. A package is reported once, then not again until it starts
 * or comes back to the front.
 */
class CloseDetector(
    private val backgroundMs: Long = 30_000,
) {
    private class Watched {
        val pids = HashSet<Int>()
        var pausedAt: Long? = null
        var closed = false
    }

    private val packages = HashMap<String, Watched>()

    fun onEvent(event: HelperEvent): List<String> {
        val state = packages.getOrPut(event.pkg) { Watched() }
        return when (event.type) {
            EventType.STARTED, EventType.RESUMED -> {
                state.pids += event.pid
                state.pausedAt = null
                state.closed = false
                emptyList()
            }
            EventType.PAUSED -> {
                if (!state.closed) state.pausedAt = event.atMs
                emptyList()
            }
            EventType.DIED -> {
                state.pids -= event.pid
                if (state.pids.isEmpty()) close(event.pkg, state) else emptyList()
            }
            EventType.BOUND, EventType.CREATED, EventType.HELD, EventType.RELEASED -> emptyList()
        }
    }

    /** Packages reported closed that haven't started or come back to the front since. */
    fun closed(): Set<String> = packages.filterValues { it.closed }.keys.toSet()

    /** Packages with a process alive, as far as the events tell. */
    fun running(): Set<String> = packages.filterValues { it.pids.isNotEmpty() }.keys.toSet()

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
}
