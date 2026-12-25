package io.github.theprismsystem.savehalla.helper

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly

/** Pauses and resumes a process, which the helper can do to any app's process as root. */
@DeviceOnly
object Signals {
    fun stop(pid: Int) = send(pid, OsConstants.SIGSTOP)

    fun resume(pid: Int) = send(pid, OsConstants.SIGCONT)

    private fun send(
        pid: Int,
        signal: Int,
    ) {
        try {
            Os.kill(pid, signal)
        } catch (e: ErrnoException) {
            Log.w(HelperNames.LOG_TAG, "Couldn't signal $pid: ${e.message}")
        }
    }
}
