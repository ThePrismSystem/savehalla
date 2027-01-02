package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent

/**
 * Tells an emulator that is open from one that closed but whose process Android keeps, often for hours, to start
 * it faster. Such a process is cached, and its app has no activity left, not even one in the background.
 *
 * [adjOf] gives the oom_score_adj of a process, and [activities] what `dumpsys activity activities` prints.
 */
class OpenApps(
    private val adjOf: (Int) -> Int?,
    private val activities: () -> String?,
) {
    /**
     * Whether one of the processes [pids] is in use. A game can run in a process of its own, which goes on when Android
     * ends the emulator's main one.
     */
    fun anyInUse(pids: Set<Int>): Boolean = pids.any { pid -> adjOf(pid)?.let { it < CACHED_ADJ } == true }

    /** The packages in [processes] that are open. One that can't be told counts as open. */
    fun of(processes: Map<String, Set<Int>>): Set<String> {
        val cached = processes.filterValues { pids -> pids.all { (adjOf(it) ?: 0) >= CACHED_ADJ } }.keys
        val shown = if (cached.isEmpty()) null else activities()?.takeUnless { TIMEOUT in it }?.let(::packagesIn)
        return if (shown.isNullOrEmpty()) processes.keys else processes.keys - (cached - shown)
    }

    /**
     * As [of], but ends each closed package in [look] that still has a process, before its saves are written. Such a
     * process can be used again at the next start, and then goes on with the save it read before. One that [end]
     * doesn't end counts as open, and so does one that is still [settling], as it can be writing its save.
     */
    fun afterEnding(
        processes: Map<String, Set<Int>>,
        look: Collection<String>,
        settling: Set<String>,
        end: (String, Set<Int>) -> Boolean,
    ): Set<String> {
        val open = of(processes)
        return open +
            (processes.keys - open).filter { it in look && (it in settling || !end(it, processes.getValue(it))) }
    }

    /**
     * Tells of the packages in [ending] that closed though Android keeps their process, for which it logs no
     * death.
     */
    fun ended(
        ending: Map<String, Set<Int>>,
        nowMs: Long,
    ): List<HelperEvent> =
        (ending.keys - of(ending)).map { HelperEvent(EventType.ENDED, it, ending.getValue(it).first(), nowMs) }

    private fun packagesIn(dump: String): Set<String> = ACTIVITY.findAll(dump).map { it.groupValues[1] }.toSet()

    private companion object {
        /** Android's CACHED_APP_MIN_ADJ. */
        const val CACHED_ADJ = 900

        /** In a dump that Android cut off, which can lack activities. */
        const val TIMEOUT = "DUMP TIMEOUT"

        /** Other lines can still name an activity that ended, such as the last one that turned the screen. */
        val ACTIVITY = Regex("""Hist\s+#\d+: ActivityRecord\{\S+ u\d+ ([^/\s]+)/""")
    }
}
