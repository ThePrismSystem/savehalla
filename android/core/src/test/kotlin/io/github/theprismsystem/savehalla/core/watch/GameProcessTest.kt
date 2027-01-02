package io.github.theprismsystem.savehalla.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals

/** The holds of an emulator whose game runs in a process of its own, such as `<package>:game`. */
class GameProcessTest {
    private val parser =
        EventLogParser(
            object : ProcessCheck {
                override fun isSystemServer(pid: Int) = pid == SYSTEM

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
                ) = true
            },
        )
    private val detector = CloseDetector()
    private val gate = LaunchGate()

    /** How readily Android ends each process. */
    private val adj = HashMap<Int, Int>()
    private val apps = OpenApps(adj::get) { null }
    private val held = mutableListOf<Int>()

    private fun log(
        second: Int,
        tag: String,
        body: String,
        pid: Int = SYSTEM,
    ) {
        val event = parser.parse("$second.000 $pid $pid I $tag: [$body]", setOf(PKG)) ?: return
        detector.onEvent(event)
        gate
            .onEvent(event, setOf(PKG), detector.closed(), event.atMs) {
                apps.anyInUse(detector.processes()[PKG].orEmpty() - event.pid)
            }?.let { held += it.pid }
    }

    private fun starts(
        second: Int,
        pid: Int,
        process: String,
    ) {
        adj[pid] = 0
        log(second, "am_proc_start", "0,$pid,10200,$process,activity,{x}")
        log(second, "am_proc_bound", "0,$pid,$process")
    }

    /** A shortcut opens the game's process, which then starts a service of the main one. */
    @Test
    fun aMainProcessThatTheGameStartsIsNotHeld() {
        starts(100, 900, "$PKG:emu")
        starts(101, 901, PKG)
        assertEquals(emptyList(), held)
    }

    /** Android ends the library behind a large game, and the way back or a job starts it again. */
    @Test
    fun aMainProcessThatComesBackUnderAGameIsNotHeld() {
        starts(100, 800, PKG)
        gate.release(PKG, 800)
        starts(110, 801, "$PKG:game")
        log(900, "am_proc_died", "0,800,$PKG,900,16")
        starts(1000, 802, PKG)
        assertEquals(listOf(800), held)
    }

    @Test
    fun whatIsLeftOfAnEarlierGameDoesNotStopAHold() {
        starts(100, 801, "$PKG:game")
        adj[801] = 950
        starts(1000, 802, PKG)
        assertEquals(listOf(802), held)
    }

    private companion object {
        const val PKG = "org.emu"
        const val SYSTEM = 477
    }
}
