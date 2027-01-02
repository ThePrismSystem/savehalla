package io.github.theprismsystem.savehalla.helper

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.watch.ProcessCheck
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EventFollowerTest {
    private val proc: File = Files.createTempDirectory("proc").toFile()
    private val events = mutableListOf<HelperEvent>()

    private var now = 0L

    /** Every process but [STRANGER] belongs to the package it is named for. None is system_server. */
    private object Owners : ProcessCheck {
        override fun isSystemServer(pid: Int) = false

        override fun owns(
            pid: Int,
            pkg: String,
        ) = true

        override fun isUidOf(
            uid: Int,
            pkg: String,
        ) = true

        override fun hasUidOf(
            pid: Int,
            pkg: String,
        ) = pid != STRANGER
    }

    private val follower = EventFollower({ events += it }, Owners, proc) { now }

    private fun process(
        pid: Int,
        name: String,
    ) {
        File(proc, "$pid").mkdirs()
        File(proc, "$pid/cmdline").writeText("$name\u0000")
    }

    @AfterTest
    fun cleanUp() {
        proc.deleteRecursively()
    }

    @Test
    fun missedDeathIsFound() {
        process(100, PKG)
        follower.watch(setOf(PKG))
        assertEquals(listOf(EventType.STARTED), events.map { it.type })
        // The emulator dies and the event log never says so.
        File(proc, "100").deleteRecursively()
        follower.checkKnownProcesses()
        assertEquals(listOf(EventType.STARTED, EventType.DIED), events.map { it.type })
        assertEquals(100, events.last().pid)
        // Found once, not on every look.
        follower.checkKnownProcesses()
        assertEquals(2, events.size)
    }

    @Test
    fun aQuickRestartEndsTheLastProcessFirst() {
        process(100, PKG)
        follower.watch(setOf(PKG))
        File(proc, "100").deleteRecursively()
        process(101, PKG)
        follower.watch(setOf(PKG))
        assertEquals(
            listOf(EventType.STARTED to 100, EventType.DIED to 100, EventType.STARTED to 101),
            events.map { it.type to it.pid },
        )
    }

    @Test
    fun aSilentLogLeavesItToProc() {
        follower.watch(setOf(PKG))
        process(100, PKG)
        process(STRANGER, PKG)
        now = MINUTE - 1
        follower.look()
        assertEquals(emptyList(), events)
        now = MINUTE
        follower.look()
        assertEquals(listOf(100), events.map { it.pid })
        // Each look at the watched packages reads /proc too.
        process(101, "$PKG:game")
        follower.watch(setOf(PKG))
        assertEquals(listOf(100, 101), events.map { it.pid })
    }

    @Test
    fun restartsResetAfterALongRun() {
        val restarts = LogRestarts(attempts = 3, longRunMs = MINUTE, soonMs = 2, laterMs = 100)
        assertEquals(listOf(2L, 4L), List(2) { restarts.ended(ranMs = 1_000) })
        // A run of an hour: logcat works, so the count starts again.
        assertEquals(0, restarts.ended(ranMs = 60 * MINUTE))
        assertEquals(listOf(2L, 4L), List(2) { restarts.ended(ranMs = 1_000) })
        assertFalse(restarts.failing)
        // Tried again later, however often it fails.
        assertEquals(listOf(100L, 100L), List(2) { restarts.ended(ranMs = 1_000) })
        assertTrue(restarts.failing)
        restarts.ended(ranMs = 60 * MINUTE)
        assertFalse(restarts.failing)
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val MINUTE = 60_000L
        const val STRANGER = 300
    }
}
