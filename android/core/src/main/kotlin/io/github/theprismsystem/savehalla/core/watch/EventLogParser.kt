package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent

/**
 * Reads `logcat -b events -v brief` lines. Resume and pause lines name only the activity class,
 * which needn't start with the package, so the parser remembers which watched package each
 * process ID belongs to, from start lines and from [seed].
 */
class EventLogParser {
    private val packages = HashMap<Int, String>()

    /** Processes already running when the log is first read, as [ProcSnapshot.read] gives them. */
    fun seed(running: Map<Int, String>) {
        packages.putAll(running)
    }

    fun parse(
        line: String,
        watched: Set<String>,
        nowMs: Long,
    ): HelperEvent? {
        val match = LINE.matchEntire(line.trim()) ?: return null
        val (tag, linePid, body) = match.destructured
        val fields = body.split(',')
        return when (tag) {
            "am_proc_start" -> process(fields, watched, nowMs, EventType.STARTED)
            "am_proc_died", "am_kill" -> process(fields, watched, nowMs, EventType.DIED)
            "wm_on_resume_called", "am_on_resume_called" -> activity(fields, linePid, watched, nowMs, EventType.RESUMED)
            "wm_on_paused_called", "am_on_paused_called" -> activity(fields, linePid, watched, nowMs, EventType.PAUSED)
            else -> null
        }
    }

    /** `[user,pid,process,...]` for starts (with the UID between them), deaths and kills. */
    private fun process(
        fields: List<String>,
        watched: Set<String>,
        nowMs: Long,
        type: EventType,
    ): HelperEvent? {
        val nameAt = if (type == EventType.STARTED) START_NAME else DEATH_NAME
        val pid = fields.getOrNull(1)?.trim()?.toIntOrNull()
        val pkg =
            fields
                .getOrNull(nameAt)
                ?.trim()
                ?.substringBefore(':')
                ?.takeIf { it in watched }
        if (pid == null || pkg == null) return null
        if (type == EventType.STARTED) packages[pid] = pkg else packages.remove(pid)
        return HelperEvent(type, pkg, pid, nowMs)
    }

    /** `[token,component,reason]`, logged by the activity's own process. */
    private fun activity(
        fields: List<String>,
        linePid: String,
        watched: Set<String>,
        nowMs: Long,
        type: EventType,
    ): HelperEvent? {
        val pid = linePid.toIntOrNull()
        val component = fields.getOrNull(1)?.trim().orEmpty()
        val known = pid?.let { packages[it] }?.takeIf { it in watched }
        val pkg = known ?: watched.firstOrNull { named(component, it) }
        return if (pid != null && pkg != null) HelperEvent(type, pkg, pid, nowMs) else null
    }

    private fun named(
        component: String,
        pkg: String,
    ): Boolean = component.substringBefore('/') == pkg || component.startsWith("$pkg.")

    private companion object {
        val LINE = Regex("""^[VDIWEF]/([a-z_]+)\s*\(\s*(\d+)\):\s*\[(.*)]$""")
        const val START_NAME = 3
        const val DEATH_NAME = 2
    }
}
