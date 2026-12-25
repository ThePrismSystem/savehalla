package io.github.theprismsystem.savehalla.core.start

/**
 * When to run the root command again after the helper didn't start: [firstMs] after the first failure, then
 * twice as long each time, up to [longestMs].
 */
class StartBackoff(
    private val firstMs: Long = 20_000,
    private val longestMs: Long = 300_000,
) {
    private var waitMs = 0L
    private var notBeforeMs = Long.MIN_VALUE

    fun isDue(nowMs: Long): Boolean = nowMs >= notBeforeMs

    fun failed(nowMs: Long) {
        waitMs = if (waitMs == 0L) firstMs else minOf(waitMs * 2, longestMs)
        notBeforeMs = nowMs + waitMs
    }

    fun worked() {
        waitMs = 0
        notBeforeMs = Long.MIN_VALUE
    }
}
