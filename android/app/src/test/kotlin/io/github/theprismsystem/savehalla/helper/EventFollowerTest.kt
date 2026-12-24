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

    /** Every process belongs to the package it is named for; none is system_server. */
    private object Owners : ProcessCheck {
        override fun isSystemServer(pid: Int) = false

        override fun owns(
            pid: Int,
            pkg: String,
        ) = true
    }

    private val follower = EventFollower({ events += it }, Owners, proc)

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
    fun restartsResetAfterALongRun() {
        val restarts = LogRestarts(attempts = 3, longRunMs = MINUTE)
        assertFalse(restarts.ended(ranMs = 1_000))
        assertFalse(restarts.ended(ranMs = 1_000))
        // A run of an hour: logcat works, so the count starts again.
        assertFalse(restarts.ended(ranMs = 60 * MINUTE))
        assertFalse(restarts.ended(ranMs = 1_000))
        assertFalse(restarts.ended(ranMs = 1_000))
        assertEquals(2, restarts.shortRuns)
        assertTrue(restarts.ended(ranMs = 1_000))
    }

    private companion object {
        const val PKG = "org.dolphinemu.dolphinemu"
        const val MINUTE = 60_000L
    }
}
