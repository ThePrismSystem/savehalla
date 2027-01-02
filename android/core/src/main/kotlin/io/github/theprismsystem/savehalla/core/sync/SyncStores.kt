package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.library.LibraryIndex
import io.github.theprismsystem.savehalla.core.match.MatchAnswers
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import kotlinx.serialization.Serializable

/** When the game folders were last scanned, RomM's games last read, and the helper last told what to watch started. */
@Serializable
data class RefreshTimes(
    val libraryMs: Long = 0,
    val catalogMs: Long = 0,
    val helperStartedMs: Long = 0,
    /** Counts the times a new look was asked for. A look that began before one doesn't answer it. */
    val asked: Int = 0,
    /** When the files that gave no ID were last to be opened again. */
    val retriedMs: Long = 0,
) {
    /** The game folders are to be scanned again at the next sync. */
    fun rescan() = copy(libraryMs = 0, asked = asked + 1)

    /** RomM's games are to be read again at the next sync. */
    fun reread() = copy(catalogMs = 0, asked = asked + 1)
}

/**
 * Whether [limitMs] or more have passed from this time to [now]. A time well ahead of [now] was noted while the
 * device's clock was ahead, so it counts as long ago. A little ahead is a look that another sync finished since.
 */
internal fun Long.isOver(
    limitMs: Long,
    now: Long,
): Boolean = now - this !in -minOf(limitMs, CLOCK_SLACK_MS) until limitMs

private const val CLOCK_SLACK_MS = 60L * 60 * 1000

/** Notes a look that began at [began], unless another was asked for since. */
internal fun JsonFileStore<RefreshTimes>.looked(
    began: RefreshTimes,
    change: (RefreshTimes) -> RefreshTimes,
) = update { if (it.asked == began.asked) change(it) else it }

data class SyncStores(
    val settings: JsonFileStore<Settings>,
    val records: JsonFileStore<SyncRecords>,
    val library: JsonFileStore<LibraryIndex>,
    val answers: JsonFileStore<MatchAnswers>,
    val times: JsonFileStore<RefreshTimes>,
)

data class SyncClock(
    val now: () -> Long,
    val sleep: suspend (Long) -> Unit,
)
