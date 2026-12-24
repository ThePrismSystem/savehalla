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
}

/** [ProcessCheck] on the /proc at [procRoot]; [uidOf] gives a package's UID from packages.list. */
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
            uid % PER_USER == appId % PER_USER &&
            (name == UNNAMED || name?.substringBefore(':') == pkg)
    }

    private fun name(pid: Int): String? = read(pid, "cmdline")?.substringBefore('\u0000')

    private fun uid(pid: Int): Int? =
        read(pid, "status")
            ?.lineSequence()
            ?.firstOrNull { it.startsWith("Uid:") }
            ?.split(WHITESPACE)
            ?.getOrNull(1)
            ?.toIntOrNull()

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

        /** Android's UID range per user: a package's UID for user N is N * PER_USER + its app ID. */
        const val PER_USER = 100_000
        val WHITESPACE = Regex("\\s+")
    }
}
