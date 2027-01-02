package io.github.theprismsystem.savehalla.helper

import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.watch.HoldRecord
import io.github.theprismsystem.savehalla.core.watch.LaunchGate
import io.github.theprismsystem.savehalla.core.watch.ProcessOwner

/** Pauses the processes of holds and resumes them, and keeps the [record] that a later helper goes by. */
@DeviceOnly
internal class Pauses(
    private val owner: ProcessOwner,
    private val record: HoldRecord,
) {
    /** False for a process that isn't really the emulator, whatever the event said. */
    fun start(hold: LaunchGate.Hold): Boolean {
        if (!owner.owns(hold.pid, hold.pkg)) {
            Log.w(HelperNames.LOG_TAG, "Not holding ${hold.pid}: it isn't ${hold.pkg}")
            return false
        }
        record.add(hold.pid)
        Signals.stop(hold.pid)
        return true
    }

    fun end(hold: LaunchGate.Hold) {
        Signals.resume(hold.pid)
        record.remove(hold.pid)
    }
}
