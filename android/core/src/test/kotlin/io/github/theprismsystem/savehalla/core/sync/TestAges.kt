package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.File

/** Safety copies in [dir] for a test that deletes none by age. The device's uptime stands still. */
fun safetyIn(
    dir: File,
    shared: SharedCopies? = null,
    now: () -> Long,
): SafetyCopies {
    val notes = JsonFileStore(File(dir, "ages.json"), AgeNotes.serializer()) { AgeNotes() }
    return SafetyCopies(dir, now, CopyAges(notes) { Uptime(1, 0) }, shared)
}
