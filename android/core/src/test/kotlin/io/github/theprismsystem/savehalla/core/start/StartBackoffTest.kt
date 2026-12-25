package io.github.theprismsystem.savehalla.core.start

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StartBackoffTest {
    private val backoff = StartBackoff(firstMs = 20, longestMs = 50)

    /** How long after a failure at [atMs] the next start is due. */
    private fun waitAfterFailure(atMs: Long): Long {
        backoff.failed(atMs)
        return (0..1_000L).first { backoff.isDue(atMs + it) }
    }

    @Test
    fun waitsLongerAfterEachFailureUpToTheLongest() {
        assertTrue(backoff.isDue(0))
        assertEquals(listOf(20L, 40L, 50L, 50L), listOf(0L, 100L, 200L, 300L).map(::waitAfterFailure))
    }

    @Test
    fun aStartThatWorkedStartsOver() {
        waitAfterFailure(0)
        assertFalse(backoff.isDue(1))
        backoff.worked()
        assertTrue(backoff.isDue(1))
        assertEquals(20, waitAfterFailure(1))
    }
}
