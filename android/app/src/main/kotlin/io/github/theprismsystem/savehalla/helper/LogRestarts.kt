package io.github.theprismsystem.savehalla.helper

/**
 * When to start logcat again. After [attempts] runs in a row that each ended within [longRunMs], it
 * counts as failing and is tried only every [laterMs]. A run that lasted longer starts the count again.
 */
internal class LogRestarts(
    private val attempts: Int = 3,
    private val longRunMs: Long = 60_000,
    private val soonMs: Long = 2_000,
    private val laterMs: Long = 300_000,
) {
    /** Short runs in a row so far. */
    var shortRuns = 0
        private set

    /** Whether logcat keeps ending at once, so /proc has to do until it's tried again. */
    val failing: Boolean get() = shortRuns >= attempts

    /** Notes a run that lasted [ranMs] and says how long to wait before the next. */
    fun ended(ranMs: Long): Long {
        shortRuns = if (ranMs >= longRunMs) 0 else shortRuns + 1
        return if (failing) laterMs else soonMs * shortRuns
    }
}
