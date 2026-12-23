package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class CloseDetectorTest {
    private val detector = CloseDetector()

    private fun event(
        type: EventType,
        pid: Int = 1,
        at: Long = 0,
    ) = detector.onEvent(HelperEvent(type, PKG, pid, at))

    @Test
    fun runningListsPackagesWithALiveProcess() {
        assertEquals(emptySet(), detector.running())
        event(EventType.STARTED, pid = 1)
        event(EventType.STARTED, pid = 2)
        detector.onEvent(HelperEvent(EventType.STARTED, "other.emu", 3, 0))
        event(EventType.DIED, pid = 1)
        assertEquals(setOf(PKG, "other.emu"), detector.running())
        event(EventType.DIED, pid = 2)
        assertEquals(setOf("other.emu"), detector.running())
    }

    @Test
    fun deathClosesAtOnce() {
        event(EventType.STARTED)
        assertEquals(listOf(PKG), event(EventType.DIED))
    }

    @Test
    fun backgroundClosesAfterThirtySeconds() {
        event(EventType.STARTED)
        event(EventType.PAUSED, at = 0)
        assertEquals(emptyList(), detector.onTick(29_999))
        assertEquals(listOf(PKG), detector.onTick(30_000))
    }

    @Test
    fun resumeCancelsTimer() {
        event(EventType.STARTED)
        event(EventType.PAUSED, at = 0)
        event(EventType.RESUMED, at = 10_000)
        assertEquals(emptyList(), detector.onTick(60_000))
    }

    @Test
    fun closesOnlyOnce() {
        event(EventType.STARTED)
        event(EventType.PAUSED, at = 0)
        assertEquals(listOf(PKG), detector.onTick(30_000))
        assertEquals(emptyList(), detector.onTick(31_000))
        assertEquals(emptyList(), event(EventType.DIED))
        assertEquals(emptyList(), event(EventType.DIED))
    }

    @Test
    fun deathOfOldPidAfterRestartDoesNotClose() {
        event(EventType.STARTED, pid = 1)
        event(EventType.STARTED, pid = 2)
        assertEquals(emptyList(), event(EventType.DIED, pid = 1))
        assertEquals(listOf(PKG), event(EventType.DIED, pid = 2))
    }

    @Test
    fun reopenedPackageClosesAgain() {
        event(EventType.STARTED, pid = 1)
        assertEquals(listOf(PKG), event(EventType.DIED, pid = 1))
        event(EventType.STARTED, pid = 2)
        assertEquals(listOf(PKG), event(EventType.DIED, pid = 2))
    }

    @Test
    fun pauseAfterCloseStartsNoTimer() {
        event(EventType.STARTED)
        event(EventType.PAUSED, at = 0)
        detector.onTick(30_000)
        event(EventType.PAUSED, at = 40_000)
        assertEquals(emptyList(), detector.onTick(80_000))
    }

    @Test
    fun deathDuringBackgroundClosesOnce() {
        event(EventType.STARTED)
        event(EventType.PAUSED, at = 0)
        assertEquals(listOf(PKG), event(EventType.DIED, at = 5_000))
        assertEquals(emptyList(), detector.onTick(30_000))
    }

    @Test
    fun packagesAreSeparate() {
        event(EventType.STARTED)
        detector.onEvent(HelperEvent(EventType.STARTED, "other", 9, 0))
        assertEquals(listOf("other"), detector.onEvent(HelperEvent(EventType.DIED, "other", 9, 0)))
        assertEquals(emptyList(), detector.onTick(60_000))
    }

    @Test
    fun closedListsPackagesUntilTheyStartAgain() {
        event(EventType.STARTED, pid = 1)
        assertEquals(emptySet(), detector.closed())
        event(EventType.DIED, pid = 1)
        assertEquals(setOf(PKG), detector.closed())
        event(EventType.STARTED, pid = 2)
        assertEquals(emptySet(), detector.closed())
    }

    @Test
    fun launchAndHoldEventsChangeNothing() {
        event(EventType.STARTED, pid = 1)
        event(EventType.DIED, pid = 1)
        listOf(EventType.BOUND, EventType.CREATED, EventType.HELD, EventType.RELEASED).forEach {
            assertEquals(emptyList(), event(it, pid = 1))
        }
        assertEquals(setOf(PKG), detector.closed())
        assertEquals(emptySet(), detector.running())
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
    }
}
