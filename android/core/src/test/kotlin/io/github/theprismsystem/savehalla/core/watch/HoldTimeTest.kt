package io.github.theprismsystem.savehalla.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HoldTimeTest {
    private val long = HoldTime.on(34)
    private val short = HoldTime.on(35)

    @Test
    fun popupDeadlineLeavesTimeForThePull() {
        // Held at 1 s, asked at 6 s: the hold ends at 61 s, and the pull keeps its 15 s.
        assertEquals(40_000, long.answerWindowMs(heldAtMs = 1_000, nowMs = 6_000))
        assertEquals(0, long.answerWindowMs(heldAtMs = 1_000, nowMs = 50_000))
    }

    @Test
    fun writesStopBeforeTheHoldEnds() {
        // Held at 1 s, the helper lets the emulator run at 61 s, whether or not this session hears
        // of it. A restore that starts must have 5 s to finish first.
        assertTrue(long.mayWrite(heldAtMs = 1_000, nowMs = 55_999))
        assertFalse(long.mayWrite(heldAtMs = 1_000, nowMs = 56_000))
    }

    @Test
    fun theHoldEndsBeforeAndroid15EndsTheEmulator() {
        assertTrue(short.limitMs < 15_000)
        assertEquals(5_000, short.answerWindowMs(heldAtMs = 0, nowMs = 3_000))
        // An answer at the last moment still leaves time to download before the last write may start.
        assertTrue(short.mayWrite(heldAtMs = 0, nowMs = 10_999))
        assertFalse(short.mayWrite(heldAtMs = 0, nowMs = 11_000))
    }
}
