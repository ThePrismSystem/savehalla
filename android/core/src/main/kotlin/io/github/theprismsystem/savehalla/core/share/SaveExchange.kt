package io.github.theprismsystem.savehalla.core.share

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
     * as in [ShareSide.give].
     */
    suspend fun copy(
        from: String,
        games: Map<String, List<String>>,
        same: Boolean = false,
    ): Map<String, Map<String, CopyOutcome>> {
        folder.deleteRecursively()
        return try {
            val paths = games.values.flatten().distinct()
            val units = attempt { tools.with(from) { it.take(paths, folder) } }
            games.mapValues { (pkg, wanted) ->
                val there = units.found.filterKeys { it in wanted }
                val given =
                    if (there.isEmpty()) Attempt(emptyMap()) else attempt { tools.with(pkg) { it.give(there, same) } }
                wanted.associateWith { units.failed ?: given.failed ?: given.found[it] ?: CopyOutcome.NoSave }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    private class Attempt<T>(
        val found: Map<String, T>,
        val failed: CopyOutcome? = null,
    )

    private suspend fun <T> attempt(block: suspend () -> Map<String, T>): Attempt<T> =
        try {
            Attempt(block())
        } catch (e: IOException) {
            Attempt(emptyMap(), CopyOutcome.Failed(e.message.orEmpty()))
        }
}
