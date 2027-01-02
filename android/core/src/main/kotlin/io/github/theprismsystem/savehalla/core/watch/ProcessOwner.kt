package io.github.theprismsystem.savehalla.core.watch

import java.io.File
import java.io.IOException

/** What /proc says about a process ID from the event log, which any app can write to. */
interface ProcessCheck {
    /** Whether [pid] is system_server, the only writer of the process lines worth believing. */
    fun isSystemServer(pid: Int): Boolean

    /**
     * Whether [pid] runs as [pkg]: with the package's UID, and named [pkg] or `[pkg]:<name>`, or not
     * named yet, as at am_proc_bound.
     */
    fun owns(
        pid: Int,
        pkg: String,
    ): Boolean

    /**
     * Whether [uid] is [pkg]'s. Any app can name a process like the package, but not give it the UID. Also
     * true when the package's UID can't be read, so a start isn't missed.
     */
    fun isUidOf(
        uid: Int,
        pkg: String,
    ): Boolean

    /** [isUidOf] for the UID of [pid]. True for a process that is gone. */
    fun hasUidOf(
        pid: Int,
        pkg: String,
    ): Boolean
}

/**
 * [ProcessCheck] on the /proc at [procRoot]. [uidOf] gives a package's UID from packages.list, which is its UID
 * for the main user. A clone of the package in another Android user has another UID and isn't the package
 * here: its saves are in that user's folders, which the helper doesn't serve.
 */
class ProcessOwner(
    private val procRoot: File,
    private val uidOf: (String) -> Int?,
) : ProcessCheck {
    @Volatile
    private var systemServer: Int? = null

    override fun isSystemServer(pid: Int): Boolean {
        if (pid == systemServer) return true
        val found = name(pid) == SYSTEM_SERVER && uid(pid) == SYSTEM_UID
        if (found) systemServer = pid
        return found
    }

    override fun owns(
        pid: Int,
        pkg: String,
    ): Boolean {
        val appId = uidOf(pkg)
        val uid = uid(pid)
        val name = name(pid)
        return appId != null &&
            uid != null &&
            uid == appId &&
            (name == UNNAMED || name?.substringBefore(':') == pkg)
    }

    override fun isUidOf(
        uid: Int,
        pkg: String,
    ): Boolean = uidOf(pkg)?.let { it == uid } ?: true

    override fun hasUidOf(
        pid: Int,
        pkg: String,
    ): Boolean = uid(pid)?.let { isUidOf(it, pkg) } ?: true

    /** Whether [pid] is one of [packages]' processes, stopped by a signal. */
    fun isStopped(
        pid: Int,
        packages: Collection<String>,
    ): Boolean = status(pid, "State:") == STOPPED && packages.any { owns(pid, it) }

    /** When [pid] started, in the kernel's ticks. With the ID it names one process until the device restarts. */
    fun startOf(pid: Int): String? =
        // The name in brackets before it can hold spaces.
        read(pid, "stat")?.substringAfterLast(") ", "")?.split(' ')?.getOrNull(START_FIELD)

    private fun name(pid: Int): String? = read(pid, "cmdline")?.substringBefore('\u0000')

    private fun uid(pid: Int): Int? = status(pid, "Uid:")?.toIntOrNull()

    /** The first value of [field] in the process's status. */
    private fun status(
        pid: Int,
        field: String,
    ): String? =
        read(pid, "status")
            ?.lineSequence()
            ?.firstOrNull { it.startsWith(field) }
            ?.split(WHITESPACE)
            ?.getOrNull(1)

    private fun read(
        pid: Int,
        file: String,
    ): String? =
        try {
            File(File(procRoot, pid.toString()), file).readText()
        } catch (_: IOException) {
            null
        }

    private companion object {
        const val SYSTEM_SERVER = "system_server"
        const val SYSTEM_UID = 1000

        /** A new app process's name until it binds its application, which comes after am_proc_bound. */
        const val UNNAMED = "<pre-initialized>"

        /** /proc's letter for a process that a signal stopped. */
        const val STOPPED = "T"

        /** Where the start time is in /proc's stat, counted from the state. */
        const val START_FIELD = 19
        val WHITESPACE = Regex("\\s+")
    }
}
