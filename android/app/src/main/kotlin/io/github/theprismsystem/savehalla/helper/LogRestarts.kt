package io.github.theprismsystem.savehalla.helper

/**
 * When to stop restarting logcat: after [attempts] runs in a row that each ended within
 * [longRunMs]. A run that lasted longer starts the count again, so a few restarts spread over days
 * never add up to giving up.
 */
internal class LogRestarts(
    private val attempts: Int = 3,
    private val longRunMs: Long = 60_000,
) {
    /** Short runs in a row so far. */
    var shortRuns = 0
        private set

    /** Notes a run that lasted [ranMs]; true when it is time to give up. */
    fun ended(ranMs: Long): Boolean {
        shortRuns = if (ranMs >= longRunMs) 0 else shortRuns + 1
        return shortRuns >= attempts
    }
}
