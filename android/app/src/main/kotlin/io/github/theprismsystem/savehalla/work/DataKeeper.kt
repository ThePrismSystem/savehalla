package io.github.theprismsystem.savehalla.work

import android.util.Log
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.data.DataFolder
import io.github.theprismsystem.savehalla.core.data.KeptUp
import io.github.theprismsystem.savehalla.core.sync.SafetyCopies
import io.github.theprismsystem.savehalla.core.sync.forLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Copies what changes to the player's folder, and moves the finished save backups there, while the app runs. One that
 * fails, or finds the folder away, tries again on its own. [DataFolder.failure] tells why.
 */
@DeviceOnly
internal fun SyncGraph.keepData() {
    scope.launch {
        // The first time for what changed as the app was last stopped.
        while (true) {
            // Changes come in bursts, as in a sync.
            delay(BURST_MS)
            val kept =
                data.keepUp {
                    records
                        .read()
                        .pendingPutBacks.values
                        .toSet()
                }
            when (kept) {
                KeptUp.ALL -> dataChanged.receive()
                KeptUp.MORE -> withTimeoutOrNull(SafetyCopies.SETTLED_MS) { dataChanged.receive() }
                KeptUp.NOT_NOW -> withTimeoutOrNull(RETRY_MS) { dataChanged.receive() }
            }
        }
    }
    scope.launch {
        data.failure.filterNotNull().collect { Log.w("data", "Couldn't copy to the data folder: ${it.forLog()}") }
    }
}

/** Takes the settings, answers and sync history from [folder], and goes on with it. The player signs in again. */
@DeviceOnly
internal fun SyncGraph.restoreData(folder: File) =
    data.restore(folder) { stored ->
        answers.write(stored.answers)
        records.write(stored.records)
        uploads.write(stored.uploads)
        settings.write(stored.settings)
    }

private const val BURST_MS = 5_000L
private const val RETRY_MS = 15L * 60 * 1000
