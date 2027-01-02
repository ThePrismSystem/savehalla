package io.github.theprismsystem.savehalla.work

import androidx.work.WorkInfo
import io.github.theprismsystem.savehalla.DeviceOnly
import io.github.theprismsystem.savehalla.core.backup.SyncStep
import io.github.theprismsystem.savehalla.core.backup.askingFor
import io.github.theprismsystem.savehalla.core.library.ScanProgress
import io.github.theprismsystem.savehalla.core.match.catalog
import io.github.theprismsystem.savehalla.core.setup.EmulatorProgress
import io.github.theprismsystem.savehalla.core.setup.FirstSync
import io.github.theprismsystem.savehalla.core.status.StatusRow
import io.github.theprismsystem.savehalla.core.status.StatusRows
import io.github.theprismsystem.savehalla.core.status.SyncActivity
import io.github.theprismsystem.savehalla.core.status.consoleIn

/**
 * How far the first sync is, by its [scan] and [jobs]. Once it is [finished] it stays so, though each answer
 * starts a sync. [steps] are what the runs do now. Without [queued], the jobs in the list can be those from before.
 */
@DeviceOnly
internal fun SyncGraph.firstSync(
    scan: ScanProgress?,
    jobs: List<WorkInfo>,
    steps: Map<String, SyncStep>,
    queued: Boolean,
    finished: Boolean,
): FirstSync {
    val watched = settings.read().watched
    // One without a job yet hasn't been tried either.
    val untried = (jobs.untriedPackages() intersect watched) + (watched - jobs.flatMap(::packagesOf).toSet())
    val done = finished || (queued && scan == null && untried.isEmpty())
    // One that finished can have a note for the player all the same.
    val failed =
        records
            .read()
            .emulatorErrors
            .filterValues { !it.ran }
            .keys
    val progress =
        watched
            .map { EmulatorProgress(nameOf(it), jobs.phaseOf(it, it in failed), steps[it]) }
            .sortedWith(compareBy({ it.phase }, { it.name.lowercase() }))
    val questions = if (done) questions() else emptyList()
    return FirstSync(scan, listing.value, watched.size, watched.size - untried.size, done, progress, questions)
}

/** The games that wait for an answer: which RomM game one is, or which save to keep. */
@DeviceOnly
internal fun SyncGraph.questions(): List<StatusRow> {
    val watched = settings.read().watched
    val asking =
        pending
            .read()
            .askingFor(watched)
            .byEmulator
            .flatMap { (pkg, paths) -> paths.map { it to pkg } }
            .toMap()
    val games = library.read().games
    val records = records.read().askingFor(watched)
    val matches =
        StatusRows.matches(
            records,
            games.filter { it.path in asking },
            catalog.read().catalog(),
            answers.read(),
        )
    return StatusRows
        .from(records, matches, SyncActivity(), asking, { nameOf(it) })
        .first
        .map { it.copy(console = it.consoleIn(games, null)) }
}
