package io.github.theprismsystem.savehalla.core.library

import java.util.concurrent.atomic.AtomicInteger

/**
 * Makes long reads of game files wait while a starting emulator is held. The launch check has only
 * seconds for its look at the saves, often on the same SD card.
 */
object LongReads {
    private const val POLL_MS = 25L

    /** No check takes this long. A read goes on after it whatever happens. */
    private const val MOST_MS = 5_000L

    private val checks = AtomicInteger()

    /** Runs [check] with the long reads waiting. */
    suspend fun <T> pausedFor(check: suspend () -> T): T {
        checks.incrementAndGet()
        return try {
            check()
        } finally {
            checks.decrementAndGet()
        }
    }

    /** Called between the parts of a long read. Returns once no check runs. */
    fun awaitTurn() {
        var waited = 0L
        while (checks.get() > 0 && waited < MOST_MS) {
            Thread.sleep(POLL_MS)
            waited += POLL_MS
        }
    }
}
