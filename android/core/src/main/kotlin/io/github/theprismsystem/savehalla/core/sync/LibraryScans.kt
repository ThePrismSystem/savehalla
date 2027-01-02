package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.library.LibraryScanner
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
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
     * Lists the game folders when a day has passed, else only those not listed yet, and returns the time it is.
     * Syncs that start together
     * would each list everything, so the others wait and use what the first one found.
     */
    suspend fun scanWhenDue(): Long {
        val before = lastScan
        return SCANNING.withLock {
            val times = stores.times.read()
            val now = clock.now()
            val library = stores.library.read()
            // One that couldn't read a folder counts too, for those that waited for it.
            val isShared = lastScan !== before && lastScan == Scan(stores.times, times.asked)
            // An update may open files the last scan passed over.
            val isDue = library.listedBy != scanner.version || times.libraryMs.isOver(DAY_MS, now)
            val folders = stores.settings.read().scanFolders()
            if (isDue && !isShared) {
                // The files without an ID are opened again once a day, not whenever a folder can't be read.
                val retry = times.retriedMs.isOver(DAY_MS, now) || library.listedBy != scanner.version
                val scanned = scan(folders, library, retry).copy(folders = folders)
                stores.library.update { scanned.keepingChangesIn(it) }
                stores.times.looked(times) {
                    it.copy(
                        // What couldn't be read is scanned again next sync, not a day later.
                        libraryMs = if (scanned.unavailable.isEmpty()) now else it.libraryMs,
                        retriedMs = if (retry) now else it.retriedMs,
                    )
                }
                lastScan = Scan(stores.times, times.asked)
            } else {
                scanMore(folders - library.folders.orEmpty(), library, times)
            }
            now
        }
    }

    /** Lists the [folders] an emulator's settings name since the last scan, and leaves the others alone. */
    private fun scanMore(
        folders: Set<String>,
        library: LibraryIndex,
        times: RefreshTimes,
    ) {
        if (folders.isEmpty()) return
        val scanned = scan(folders, library, retry = false)
        val apart =
            library.folders
                .orEmpty()
                .filter { old -> folders.any { old.isApartFrom(it) } }
                .toSet()
        stores.library.update { library.withFolders(scanned, folders, apart).keepingChangesIn(it) }
        if (scanned.unavailable.isNotEmpty()) stores.times.looked(times) { it.copy(libraryMs = 0) }
        lastScan = Scan(stores.times, times.asked)
    }

    private fun scan(
        folders: Set<String>,
        library: LibraryIndex,
        retry: Boolean,
    ): LibraryIndex =
        scanner.scan(folders.map(::File), library, retry) { soFar ->
            stores.library.update { soFar.keepingChangesIn(it) }
        }

    /** A scan that ended, for what was [asked] by then. */
    private data class Scan(
        val store: JsonFileStore<RefreshTimes>,
        val asked: Int,
    )

    private companion object {
        val SCANNING = Mutex()

        @Volatile
        var lastScan: Scan? = null
    }
}
