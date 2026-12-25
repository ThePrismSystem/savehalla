package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import java.io.File
import java.io.IOException

/**
 * The watched packages' processes as /proc shows them: those already running when a package is
 * watched, and all of them when the event log can't be read.
 */
object ProcSnapshot {
    /** Process ID to package, for processes whose name (before any `:`) is watched. */
    fun read(
        procRoot: File,
        watched: Set<String>,
    ): Map<Int, String> =
        procRoot
            .listFiles()
            .orEmpty()
            .mapNotNull { dir ->
                val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
                val name = cmdline(dir)?.substringBefore('\u0000')?.substringBefore(':')
                if (name != null && name in watched) pid to name else null
            }.toMap()

    /** Package to the process ID of its main process, the one named just like the package. */
    fun mains(
        procRoot: File,
        watched: Set<String>,
    ): Map<String, Int> =
        procRoot
            .listFiles()
            .orEmpty()
            .mapNotNull { dir ->
                val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
                val name = cmdline(dir)?.substringBefore('\u0000')
                if (name != null && name in watched) name to pid else null
            }.toMap()

    /** Deaths, then starts, between two snapshots, in process ID order. */
    fun diff(
        before: Map<Int, String>,
        after: Map<Int, String>,
        nowMs: Long,
    ): List<HelperEvent> {
        val died = before.filter { (pid, pkg) -> after[pid] != pkg }.toSortedMap()
        val started = after.filter { (pid, pkg) -> before[pid] != pkg }.toSortedMap()
        return died.map { (pid, pkg) -> HelperEvent(EventType.DIED, pkg, pid, nowMs) } +
            started.map { (pid, pkg) -> HelperEvent(EventType.STARTED, pkg, pid, nowMs) }
    }

    private fun cmdline(dir: File): String? =
        try {
            File(dir, "cmdline").readText()
        } catch (_: IOException) {
            null
        }
}
