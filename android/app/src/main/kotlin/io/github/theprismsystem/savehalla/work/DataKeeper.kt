package io.github.theprismsystem.savehalla.work

import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.data.StoredData
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.forLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** Copies what changes to the player's folder, and moves the finished save backups there, while the app runs. */
@DeviceOnly
internal fun SyncGraph.keepData() {
    // What changed as the app was last stopped, or while the folder was away.
    dataChanged.trySend(Unit)
    scope.launch {
        while (true) {
            dataChanged.receive()
            // Changes come in bursts, as in a sync.
            delay(BURST_MS)
            if (copyData()) {
                launch {
                    delay(SafetyCopies.SETTLED_MS)
                    dataChanged.trySend(Unit)
                }
            }
        }
    }
}

/** Whether a backup is still too new to move. */
@DeviceOnly
private fun SyncGraph.copyData(): Boolean =
    try {
        data.copyOut()
        data.moveBackups(
            records
                .read()
                .pendingPutBacks.values
                .toSet(),
        )
    } catch (e: IOException) {
        // The next change tries again. Status says when the folder can't be opened.
        Log.w("data", "Couldn't copy to the data folder: ${e.forLog()}")
        false
    }

/** Takes the settings, answers and sync history from [folder], as [StoredData] does. The player signs in again. */
@DeviceOnly
internal fun SyncGraph.restoreData(folder: File) {
    val stored = StoredData.of(folder)
    answers.write(stored.answers)
    records.write(stored.records)
    uploads.write(stored.uploads)
    settings.write(stored.settings)
}

private const val BURST_MS = 5_000L
