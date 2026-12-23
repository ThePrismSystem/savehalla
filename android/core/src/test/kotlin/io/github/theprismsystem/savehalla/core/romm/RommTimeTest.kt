package io.github.theprismsystem.savehalla.core.romm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RommTimeTest {
    private val tenUtc = 1_798_020_000_000L

    @Test
    fun timeWithAZoneIsReadInIt() {
        assertEquals(tenUtc, RommTime.epochMs("2026-12-23T12:00:00+02:00"))
        assertEquals(tenUtc + 250, RommTime.epochMs("2026-12-23T10:00:00.250Z"))
    }

    @Test
    fun timeWithoutAZoneIsUtc() {
        assertEquals(tenUtc, RommTime.epochMs("2026-12-23T10:00:00"))
    }

    @Test
    fun anythingElseIsNull() {
        assertNull(RommTime.epochMs("yesterday"))
    }
}
