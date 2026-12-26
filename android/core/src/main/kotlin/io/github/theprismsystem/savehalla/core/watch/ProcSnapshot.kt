package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent
import java.io.File
import java.io.IOException

/**
 * The watched packages' processes as /proc shows them. Those already running are read when a
 * package is watched, and all of them when the event log can't be read.
 */
object ProcSnapshot {
    /** Every process's name by its ID: a package, and for its other processes `:` and a name of their own. */
    fun names(procRoot: File): Map<Int, String> =
        procRoot
            .listFiles()
            .orEmpty()
            .mapNotNull { dir ->
                val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
                cmdline(dir)?.substringBefore('\u0000')?.let { pid to it }
            }.toMap()

    /** Process ID to package, for the processes in [names] of the [watched] packages. */
    fun read(
        names: Map<Int, String>,
        watched: Set<String>,
    ): Map<Int, String> = names.mapValues { it.value.substringBefore(':') }.filterValues { it in watched }

    /** Package to the process ID of its main process, the one in [names] named just like the package. */
    fun mains(
        names: Map<Int, String>,
        watched: Set<String>,
    ): Map<String, Int> = names.filterValues { it in watched }.map { (pid, name) -> name to pid }.toMap()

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
