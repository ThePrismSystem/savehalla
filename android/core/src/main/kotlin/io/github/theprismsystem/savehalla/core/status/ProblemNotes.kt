package io.github.theprismsystem.savehalla.core.status

import io.github.theprismsystem.savehalla.core.backup.EmulatorError
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.IOException

/**
 * Notes [error] for [pkg], which the player knows as [name], and returns the notification for it, or null when they
 * were told before. On full storage it can't be noted. The notification is then about nothing known, so it stays
 * until the player clears it.
 */
fun JsonFileStore<SyncRecords>.noteProblem(
    pkg: String,
    name: String,
    error: EmulatorError,
): Attention? =
    try {
        noteError(pkg, error)?.let { Attention(it, name, error.message, pkg) }
    } catch (_: IOException) {
        Attention(error.kind, name, error.message)
    }
