package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.helper.FileEntry
import java.io.File
import java.io.IOException

/** Copies saves from one emulator to others on the device. [folder] holds them on the way. */
class SaveExchange(
    private val tools: ShareTools,
    private val folder: File,
) {
    /** Copies the save of the game at [path] from one emulator to each in [to], and tells of each. */
    suspend fun copy(
        path: String,
        from: String,
        to: List<String>,
    ): Map<String, CopyOutcome> = copy(from, to.associateWith { listOf(path) }).mapValues { it.value.getValue(path) }

    /**
     * Copies the saves of [from] to the emulators in [games], each with the paths of the games it gets. [same] is
     * as in [ShareSide.give], and [seen] gives the files that an emulator had of a game.
     */
    suspend fun copy(
        from: String,
        games: Map<String, List<String>>,
        same: Boolean = false,
        seen: (pkg: String, path: String) -> Map<String, FileEntry>? = { _, _ -> null },
    ): Map<String, Map<String, CopyOutcome>> {
        folder.deleteRecursively()
        return try {
            val paths = games.values.flatten().distinct()
            val taken =
                try {
                    tools.with(from) { it.take(paths, folder) }
                } catch (e: IOException) {
                    Taken(emptyMap(), paths.associateWith { e.toCopy() })
                }
            games.mapValues { (pkg, wanted) ->
                val there = taken.units.filterKeys { it in wanted }
                val given = if (there.isEmpty()) emptyMap() else give(pkg, there, same) { seen(pkg, it) }
                wanted.associateWith { given[it] ?: taken.failed[it] ?: CopyOutcome.NoSave }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    private suspend fun give(
        pkg: String,
        units: Map<String, SharedUnit>,
        same: Boolean,
        seen: (path: String) -> Map<String, FileEntry>?,
    ): Map<String, CopyOutcome> =
        try {
            tools.with(pkg) { it.give(units, same, seen) }
        } catch (e: IOException) {
            units.mapValues { e.toCopy() }
        }

    private fun IOException.toCopy() = CopyOutcome.Failed(message.orEmpty())
}
