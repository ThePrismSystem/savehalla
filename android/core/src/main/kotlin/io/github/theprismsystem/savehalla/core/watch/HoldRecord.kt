package io.github.theprismsystem.savehalla.core.watch

import java.io.File
import java.io.IOException

/**
 * The processes the helper holds, written to [file] before each hold. A helper that is killed can't let them go,
 * so the next one reads here which stopped processes are its own doing. Another tool can stop a game too, and
 * that one stays stopped. [startOf] tells a process from a later one with its ID. [file] is where only root
 * writes, and goes at a restart of the device.
 */
class HoldRecord(
    private val file: File,
    private val startOf: (pid: Int) -> String?,
) {
    private val held = LinkedHashMap<Int, String>()

    /** Notes [pid], about to be held. Without a start time or a file, a lost hold of it just isn't found. */
    @Synchronized
    fun add(pid: Int) {
        held[pid] = startOf(pid) ?: return
        write()
    }

    @Synchronized
    fun remove(pid: Int) {
        if (held.remove(pid) != null) write()
    }

    /** The processes an earlier helper still held when it ended, as far as they still run. */
    fun left(): List<Int> =
        try {
            file
                .readLines()
                .map { it.split(' ') }
                .mapNotNull { line -> line.first().toIntOrNull()?.takeIf { startOf(it) == line.getOrNull(1) } }
        } catch (_: IOException) {
            emptyList()
        }

    /** Forgets what an earlier helper [left], once that is let go. Another tool could stop it later. */
    @Synchronized
    fun settled() = write()

    private fun write() {
        try {
            file.writeText(held.entries.joinToString("") { (pid, start) -> "$pid $start\n" })
        } catch (_: IOException) {
            // The hold goes on, and the helper still ends it.
        }
    }
}
