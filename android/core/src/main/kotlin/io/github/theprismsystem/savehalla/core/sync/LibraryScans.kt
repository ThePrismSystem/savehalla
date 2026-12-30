package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal const val DAY_MS = 24L * 60 * 60 * 1000

/** Keeps the list of the games on the device up to date. */
internal class LibraryScans(
    private val stores: SyncStores,
    private val scanner: LibraryScanner,
    private val clock: SyncClock,
) {
    /**
     * Lists the game folders when a day has passed, and returns the time it is. Syncs that start together
     * would each list everything, so the others wait and use what the first one found.
     */
    suspend fun scanWhenDue(): Long =
        SCANNING.withLock {
            val times = stores.times.read()
            val now = clock.now()
            val library = stores.library.read()
            // An update may open files the last scan passed over.
            if (library.listedBy != scanner.version || now - times.libraryMs >= DAY_MS) {
                val settings = stores.settings.read()
                val folders = (settings.gameFolders + settings.emulatorFolders.values.flatten()).distinct()
                val scanned =
                    scanner.scan(folders.map(::File), library) { soFar ->
                        stores.library.update { soFar.keepingChangesIn(it) }
                    }
                stores.library.update { scanned.keepingChangesIn(it) }
                // What couldn't be read is scanned again next sync, not a day later.
                if (scanned.unavailable.isEmpty()) stores.times.looked(times) { it.copy(libraryMs = now) }
            }
            now
        }

    private companion object {
        val SCANNING = Mutex()
    }
}
