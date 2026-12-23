package io.github.theprismsystem.savehalla.core.backup

/**
 * Waits until an emulator has stopped writing: snapshots of its save root [quietMs] apart that
 * match. Gives the latest snapshot after [maxWaitMs] even if files keep changing.
 */
class QuietWaiter(
    private val snapshot: suspend () -> SaveSnapshot,
    private val sleep: suspend (Long) -> Unit,
    private val quietMs: Long = 2_000,
    private val maxWaitMs: Long = 60_000,
) {
    suspend fun await(): SaveSnapshot {
        var last = snapshot()
        var waited = 0L
        var settled = false
        while (!settled) {
            sleep(quietMs)
            waited += quietMs
            val next = snapshot()
            settled = next.changedSince(last).isEmpty() || waited >= maxWaitMs
            last = next
        }
        return last
    }
}
