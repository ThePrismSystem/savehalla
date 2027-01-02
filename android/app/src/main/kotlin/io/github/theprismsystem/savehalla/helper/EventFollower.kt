package io.github.theprismsystem.savehalla.helper

import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import io.github.theprismsystem.savehalla.core.watch.EventLogParser
import io.github.theprismsystem.savehalla.core.watch.LogLines
import io.github.theprismsystem.savehalla.core.watch.ProcSnapshot
import io.github.theprismsystem.savehalla.core.watch.ProcessCheck
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Follows `logcat -b events` for the watched packages' starts, deaths and trips to the background.
 * Every 2 seconds it also checks that the processes it knows of are still in /proc, which catches
 * a death the log missed. While logcat can't be kept running, or prints nothing for a while, /proc is
 * all it reads. Android can drop the events log and leave logcat running.
 */
@DeviceOnly
class EventFollower(
    private val onEvent: (HelperEvent) -> Unit,
    private val processes: ProcessCheck,
    private val proc: File = File("/proc"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val parser = EventLogParser(processes)
    private val running = ConcurrentHashMap<Int, String>()

    @Volatile
    private var watched: Set<String> = emptySet()

    @Volatile
    private var logWorks = true

    @Volatile
    private var lastLineMs = clock()

    fun start() {
        thread(isDaemon = true, name = "event-log") { followLog() }
        thread(isDaemon = true, name = "proc-poll") { pollProc() }
    }

    /**
     * Starts watching [packages]. Those already running are reported as started. Those that are gone are reported as
     * died first, as an emulator can start again before the next [look].
     */
    fun watch(packages: Set<String>) {
        watched = packages
        checkKnownProcesses()
        val names = ProcSnapshot.names(proc)
        val now = ProcSnapshot.read(names, packages).filter { (pid, pkg) -> processes.hasUidOf(pid, pkg) }
        val mains = ProcSnapshot.mains(names, packages).filterValues { it in now }
        synchronized(parser) { parser.seed(now, mains) }
        now.forEach { (pid, pkg) ->
            if (running.putIfAbsent(pid, pkg) == null) onEvent(HelperEvent(EventType.STARTED, pkg, pid, clock()))
        }
    }

    private fun followLog() {
        val restarts = LogRestarts()
        while (true) {
            val started = System.nanoTime()
            try {
                val process =
                    ProcessBuilder(LOGCAT, "-b", "events", "-T", "1", "-v", "threadtime", "-v", "epoch").start()
                LogLines.read(process.inputStream.reader()) { line ->
                    logWorks = true
                    lastLineMs = clock()
                    val event = synchronized(parser) { parser.parse(line, watched) }
                    if (event != null && !isAlive(event)) deliver(event)
                }
                process.waitFor()
            } catch (e: IOException) {
                Log.w(TAG, "logcat failed", e)
            }
            val waitMs = restarts.ended(ranMs = (System.nanoTime() - started) / NANOS_PER_MS)
            logWorks = !restarts.failing
            Log.w(TAG, "logcat stopped (${restarts.shortRuns} short runs in a row); again in $waitMs ms")
            Thread.sleep(waitMs)
            // What started meanwhile isn't in the lines that follow.
            watch(watched)
        }
    }

    /** Whether [event] says a known process died that still runs. [checkKnownProcesses] sees its real end. */
    private fun isAlive(event: HelperEvent) =
        event.type == EventType.DIED && running.containsKey(event.pid) && processes.owns(event.pid, event.pkg)

    private fun pollProc() {
        while (true) {
            Thread.sleep(POLL_MS)
            look()
        }
    }

    internal fun look() {
        if (logWorks && clock() - lastLineMs < SILENT_MS) checkKnownProcesses() else readProc()
    }

    /** Reports a death for each process it knew of that has left /proc. */
    internal fun checkKnownProcesses() {
        running.forEach { (pid, pkg) ->
            if (!File(proc, pid.toString()).exists()) deliver(HelperEvent(EventType.DIED, pkg, pid, clock()))
        }
    }

    private fun readProc() {
        ProcSnapshot
            .diff(
                HashMap(running),
                ProcSnapshot
                    .read(ProcSnapshot.names(proc), watched)
                    .filter { (pid, pkg) -> processes.hasUidOf(pid, pkg) },
                clock(),
            ).forEach(::deliver)
    }

    private fun deliver(event: HelperEvent) {
        when (event.type) {
            EventType.STARTED, EventType.RESUMED, EventType.BOUND -> running[event.pid] = event.pkg
            EventType.DIED -> running.remove(event.pid)
            else -> Unit
        }
        onEvent(event)
    }

    private companion object {
        /** By full path: the helper runs as root and shouldn't depend on its PATH. */
        const val LOGCAT = "/system/bin/logcat"
        const val TAG = HelperNames.LOG_TAG
        const val NANOS_PER_MS = 1_000_000L
        const val POLL_MS = 2_000L

        /** The system logs events all the time, so a log without one for this long isn't working. */
        const val SILENT_MS = 60_000L
    }
}
