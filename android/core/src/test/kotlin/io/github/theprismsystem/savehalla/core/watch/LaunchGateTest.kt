package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LaunchGateTest {
    private val gate = LaunchGate()

    private fun event(
        type: EventType,
        pid: Int = 1,
        at: Long = 0,
        hold: Set<String> = setOf(PKG),
        closed: Set<String> = emptySet(),
    ) = gate.onEvent(HelperEvent(type, PKG, pid, at), hold, closed, nowMs = at)

    @Test
    fun releaseAllEndsEveryHold() {
        event(EventType.BOUND, pid = 1)
        event(EventType.BOUND, pid = 2, at = 5)
        gate.ack(PKG, 2)
        assertEquals(listOf(LaunchGate.Hold(PKG, 1, 0), LaunchGate.Hold(PKG, 2, 5, acked = true)), gate.releaseAll())
        assertEquals(emptyList(), gate.due(Long.MAX_VALUE))
    }

    @Test
    fun holdsAColdStart() {
        assertEquals(LaunchGate.Hold(PKG, 1, 0), event(EventType.BOUND))
    }

    @Test
    fun holdsAWarmStartAfterAClose() {
        assertEquals(LaunchGate.Hold(PKG, 1, 5, warm = true), event(EventType.CREATED, at = 5, closed = setOf(PKG)))
    }

    @Test
    fun doesNotHoldAnEmulatorThatIsOpen() {
        assertNull(event(EventType.CREATED))
    }

    @Test
    fun doesNotHoldUnlessAsked() {
        assertNull(event(EventType.BOUND, hold = emptySet()))
        assertNull(event(EventType.CREATED, hold = setOf("other.emu"), closed = setOf(PKG)))
        listOf(EventType.STARTED, EventType.RESUMED, EventType.PAUSED).forEach { assertNull(event(it)) }
    }

    @Test
    fun resumesWhenTheAppDoesNotAnswer() {
        event(EventType.BOUND, at = 100)
        assertEquals(emptyList(), gate.due(3_099))
        assertEquals(listOf(LaunchGate.Hold(PKG, 1, 100)), gate.due(3_100))
        assertEquals(emptyList(), gate.due(70_000))
    }

    @Test
    fun ackKeepsTheHoldPastTheAnswerTime() {
        event(EventType.BOUND)
        assertTrue(gate.ack(PKG, 1))
        assertEquals(emptyList(), gate.due(59_999))
    }

    @Test
    fun resumesAtTheHoldLimit() {
        event(EventType.BOUND)
        gate.ack(PKG, 1)
        assertEquals(listOf(LaunchGate.Hold(PKG, 1, 0, acked = true)), gate.due(60_000))
    }

    @Test
    fun ackOfAHoldThatEndedIsFalse() {
        assertFalse(gate.ack(PKG, 1))
        event(EventType.BOUND)
        assertFalse(gate.ack("other.emu", 1))
        gate.due(3_000)
        assertFalse(gate.ack(PKG, 1))
    }

    @Test
    fun releaseEndsTheHold() {
        event(EventType.BOUND)
        assertNull(gate.release("other.emu", 1))
        assertEquals(LaunchGate.Hold(PKG, 1, 0), gate.release(PKG, 1))
        assertNull(gate.release(PKG, 1))
        assertEquals(emptyList(), gate.due(60_000))
    }

    @Test
    fun onePidIsHeldOnce() {
        event(EventType.BOUND)
        assertNull(event(EventType.CREATED, closed = setOf(PKG)))
        assertEquals(LaunchGate.Hold(PKG, 2, 0), event(EventType.BOUND, pid = 2))
    }

    @Test
    fun deathEndsTheHold() {
        event(EventType.BOUND)
        assertNull(event(EventType.DIED))
        assertNull(gate.release(PKG, 1))
        assertEquals(emptyList(), gate.due(60_000))
    }

    @Test
    fun doesNotHoldAStartReadLate() {
        val start = HelperEvent(EventType.BOUND, PKG, 1, 1_000)
        assertNull(gate.onEvent(start, setOf(PKG), emptySet(), nowMs = 3_001))
        assertEquals(LaunchGate.Hold(PKG, 1, 1_000), gate.onEvent(start, setOf(PKG), emptySet(), nowMs = 3_000))
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
    }
}
