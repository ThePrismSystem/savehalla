package io.github.theprismsystem.savehalla.core.watch

import io.github.theprismsystem.savehalla.core.helper.EventType
import io.github.theprismsystem.savehalla.core.helper.HelperEvent

/**
 * Reads `logcat -b events -v threadtime -v epoch` lines, which start with their time. Resume and
 * pause lines name only the activity class, which needn't start with the package, and the system
 * logs activity creation. So the parser remembers which watched package each process ID belongs to,
 * and each package's main process. It learns these from start lines and from [seed].
 *
 * Any app can write to the event log, under its own process ID. So process and activity-creation
 * lines count only from system_server. An activity line from a process the parser hasn't learned of
 * counts only once [processes] says it runs as that package. An app can also name its own process like
 * an emulator, so a start counts only with the emulator's UID. The system's lines start with the Android
 * user, and those of other users are about clones, whose saves the helper doesn't serve.
 */
class EventLogParser(
    private val processes: ProcessCheck,
) {
    private val packages = HashMap<Int, String>()
    private val mains = HashMap<String, Int>()

    /** The activities in front of each process, by what the log calls them. An app can have one on each screen. */
    private val resumed = HashMap<Int, MutableSet<String>>()

    /** Processes running when the log is first read, from [ProcSnapshot.read] and [ProcSnapshot.mains]. */
    fun seed(
        running: Map<Int, String>,
        mainProcesses: Map<String, Int>,
    ) {
        packages.putAll(running)
        // The log may have left out a pause.
        resumed.clear()
        mains.putAll(mainProcesses)
    }

    fun parse(
        line: String,
        watched: Set<String>,
    ): HelperEvent? {
        val match = LINE.matchEntire(line.trim())?.takeIf { trusted(it.destructured) }
        val stamp = match?.let { STAMP.find(line) } ?: return null
        val (linePid, tag, body) = match.destructured
        val atMs = "${stamp.groupValues[1]}${stamp.groupValues[2]}".toLong()
        val fields = body.split(',')
        return when (tag) {
            "am_proc_start" -> process(fields, watched, atMs, EventType.STARTED)
            "am_proc_died", "am_kill" -> process(fields, watched, atMs, EventType.DIED)
            "am_proc_bound" -> bound(fields, watched, atMs)
            "wm_create_activity" -> created(fields, watched, atMs)
            "wm_destroy_activity", "am_destroy_activity" -> destroyed(fields, watched, atMs)
            "wm_on_resume_called", "am_on_resume_called" -> activity(fields, linePid, watched, atMs, EventType.RESUMED)
            "wm_on_paused_called", "am_on_paused_called" -> activity(fields, linePid, watched, atMs, EventType.PAUSED)
            else -> null
        }
    }

    /** `[user,pid,process,...]` for starts (with the UID between them), deaths and kills. */
    private fun process(
        fields: List<String>,
        watched: Set<String>,
        atMs: Long,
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
        val uid = if (type == EventType.STARTED) fields.getOrNull(START_UID)?.trim()?.toIntOrNull() else null
        val isNamesake = uid != null && pkg != null && !processes.isUidOf(uid, pkg)
        if (pid == null || pkg == null || isNamesake) return null
        if (type == EventType.STARTED) {
            packages[pid] = pkg
            if (fields[nameAt].trim() == pkg) mains[pkg] = pid
        } else {
            packages.remove(pid)
            resumed.remove(pid)
            mains.remove(pkg, pid)
        }
        return HelperEvent(type, pkg, pid, atMs)
    }

    /** `[user,pid,process]`, once a main process has attached and before it runs app code. */
    private fun bound(
        fields: List<String>,
        watched: Set<String>,
        atMs: Long,
    ): HelperEvent? {
        val pid = fields.getOrNull(1)?.trim()?.toIntOrNull()
        val name = fields.getOrNull(2)?.trim()?.takeIf { it in watched }
        if (pid == null || name == null || !processes.hasUidOf(pid, name)) return null
        packages[pid] = name
        mains[name] = pid
        return HelperEvent(EventType.BOUND, name, pid, atMs)
    }

    /** `[user,token,task,component,...]`, logged by the system before the activity starts. */
    private fun created(
        fields: List<String>,
        watched: Set<String>,
        atMs: Long,
    ): HelperEvent? {
        val pkg =
            fields
                .getOrNull(CREATED_COMPONENT)
                ?.trim()
                ?.substringBefore('/')
                ?.takeIf { it in watched }
        val pid = pkg?.let { mains[it] }
        return if (pkg != null && pid != null) HelperEvent(EventType.CREATED, pkg, pid, atMs) else null
    }

    /** `[user,token,task,component,reason]`. The process can be any of the package's. */
    private fun destroyed(
        fields: List<String>,
        watched: Set<String>,
        atMs: Long,
    ): HelperEvent? {
        val component = fields.getOrElse(CREATED_COMPONENT) { "" }.trim()
        return packages.entries
            .firstOrNull { it.value in watched && component.startsWith("${it.value}/") }
            ?.let { HelperEvent(EventType.DESTROYED, it.value, it.key, atMs) }
    }

    /**
     * `[token,component,reason]`, logged by the activity's own process. A pause counts once no other activity of the
     * app is in front.
     */
    private fun activity(
        fields: List<String>,
        linePid: String,
        watched: Set<String>,
        atMs: Long,
        type: EventType,
    ): HelperEvent? {
        val pid = linePid.toIntOrNull()
        val component = fields.getOrNull(1)?.trim().orEmpty()
        val known = pid?.let { packages[it] }?.takeIf { it in watched }
        val pkg =
            known ?: watched
                .firstOrNull { named(component, it) }
                ?.takeIf { pid != null && processes.owns(pid, it) }
        if (pid == null || pkg == null) return null
        val activity = "${fields.first().trim()} $component"
        if (type == EventType.RESUMED) {
            resumed.getOrPut(pid) { mutableSetOf() } += activity
        } else {
            resumed[pid]?.remove(activity)
        }
        val inFront = resumed.filterValues { it.isNotEmpty() }.keys
        val isInFront = inFront.any { it == pid || packages[it] == pkg }
        return if (type == EventType.PAUSED && isInFront) null else HelperEvent(type, pkg, pid, atMs)
    }

    /** Whether a line counts: the system's own ones only from system_server, and about the main user. */
    private fun trusted(line: MatchResult.Destructured): Boolean {
        val (linePid, tag, body) = line
        val fromSystem = linePid.toIntOrNull()?.let(processes::isSystemServer) == true
        return tag !in SYSTEM_TAGS || (fromSystem && body.substringBefore(',').trim() == MAIN_USER)
    }

    private fun named(
        component: String,
        pkg: String,
    ): Boolean = component.substringBefore('/') == pkg || component.startsWith("$pkg.")

    private companion object {
        /** Lines only system_server writes. One from any other process is forged. */
        val SYSTEM_TAGS =
            setOf(
                "am_proc_start",
                "am_proc_died",
                "am_kill",
                "am_proc_bound",
                "wm_create_activity",
                "wm_destroy_activity",
                "am_destroy_activity",
            )

        /** When the line was logged, in seconds and thousandths. */
        val STAMP = Regex("""^\s*(\d{1,12})\.(\d{3})\s""")
        val LINE = Regex("""^[\d.]+\s+(\d+)\s+\d+\s+[VDIWEF]\s+([a-z_]+)\s*:\s*\[(.*)]$""")
        const val MAIN_USER = "0"
        const val START_UID = 2
        const val START_NAME = 3
        const val DEATH_NAME = 2
        const val CREATED_COMPONENT = 3
    }
}
