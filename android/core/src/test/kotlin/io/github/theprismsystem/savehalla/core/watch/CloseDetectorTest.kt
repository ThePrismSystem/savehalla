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

    /** A detector rebuilt from [detector]'s replay, as a client that connects late would be. */
    private fun replayed(): CloseDetector =
        CloseDetector().also { late ->
            detector.replay(setOf(PKG), 0).forEach(late::onEvent)
        }

    @Test
    fun lateClientClosesAnEmulatorAlreadyInTheBackground() {
        event(EventType.STARTED, at = 0)
        event(EventType.PAUSED, at = 1_000)
        val late = replayed()
        assertEquals(emptyList(), late.onTick(30_999))
        assertEquals(listOf(PKG), late.onTick(31_000))
    }

    @Test
    fun lateClientClosesAnEmulatorInFrontWhenItDies() {
        event(EventType.STARTED, at = 0)
        val late = replayed()
        assertEquals(setOf(PKG), late.running())
        assertEquals(emptyList(), late.onTick(60_000))
        assertEquals(listOf(PKG), late.onEvent(HelperEvent(EventType.DIED, PKG, 1, 60_000)))
    }

    @Test
    fun nothingIsReplayedForAnEmulatorAlreadyReportedClosed() {
        event(EventType.STARTED, at = 0)
        event(EventType.PAUSED, at = 0)
        detector.onTick(30_000)
        assertEquals(emptyList(), detector.replay(setOf(PKG), 0))
    }

    @Test
    fun anEmulatorOnlySeenInTheBackgroundIsNotReplayed() {
        event(EventType.PAUSED, at = 0)
        assertEquals(emptyList(), detector.replay(setOf(PKG), 0))
    }

    @Test
    fun onlyTheAskedPackagesAreReplayed() {
        event(EventType.STARTED, at = 0)
        assertEquals(emptyList(), detector.replay(setOf("other.emulator"), 0))
    }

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
    }

    @Test
    fun theEndAfterABackgroundCloseIsReportedToo() {
        event(EventType.STARTED, pid = 1)
        event(EventType.STARTED, pid = 2)
        event(EventType.PAUSED, at = 0)
        assertEquals(listOf(PKG), detector.onTick(30_000))
        assertEquals(emptyList(), event(EventType.DIED, pid = 1))
        assertEquals(listOf(PKG), event(EventType.DIED, pid = 2))
        assertEquals(emptyList(), event(EventType.DIED, pid = 2))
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
    fun anEndWithALiveProcessIsReportedAfterABackgroundClose() {
        event(EventType.STARTED, pid = 1)
        event(EventType.PAUSED, at = 0)
        assertEquals(listOf(PKG), detector.onTick(30_000))
        assertEquals(emptyMap(), detector.ending(40_000))
        assertEquals(emptyList(), event(EventType.DESTROYED, at = 40_000))
        // It can still write its save.
        assertEquals(emptyMap(), detector.ending(44_999))
        assertEquals(mapOf(PKG to setOf(1)), detector.ending(45_000))
        assertEquals(emptyMap(), detector.ending(160_000))
        assertEquals(listOf(PKG), event(EventType.ENDED, at = 46_000))
        assertEquals(emptyMap(), detector.ending(47_000))
        assertEquals(setOf(PKG), detector.closed())
    }

    @Test
    fun anEmulatorWhoseProcessAndroidStartedAnewMayHaveEnded() {
        event(EventType.STARTED, pid = 1)
        // Android can start an empty process before the end of the first one is seen.
        event(EventType.STARTED, pid = 2)
        assertEquals(emptyList(), event(EventType.DIED, pid = 1, at = 1_000))
        assertEquals(mapOf(PKG to setOf(2)), detector.ending(6_000))
        assertEquals(listOf(PKG), event(EventType.ENDED, pid = 2, at = 6_000))
    }

    @Test
    fun anEmulatorThatCameBackIsNotEnding() {
        event(EventType.STARTED, pid = 1)
        event(EventType.DESTROYED, at = 0)
        event(EventType.RESUMED, at = 1)
        assertEquals(emptyMap(), detector.ending(6_000))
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

    @Test
    fun anEmulatorThatJustLostItsLastActivityIsSettling() {
        event(EventType.STARTED, pid = 1)
        assertEquals(emptySet(), detector.settling(0))
        event(EventType.DESTROYED, at = 1_000)
        assertEquals(setOf(PKG), detector.settling(1_000))
        assertEquals(setOf(PKG), detector.settling(5_999))
        assertEquals(emptySet(), detector.settling(6_000))
        // A clock that was set back doesn't hold it up.
        assertEquals(emptySet(), detector.settling(0))
    }
}
