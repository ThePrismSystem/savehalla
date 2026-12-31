package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.IOException

/**
 * Keeps the save of a game the same in all its emulators, for the games the player wants that for. The records
 * change before a copy starts. So a run that ends partway leaves emulators that are behind, and the next one goes on.
 */
class SaveSharer(
    private val records: JsonFileStore<ShareRecords>,
    private val settings: () -> Settings,
    private val definitions: List<EmulatorDefinition>,
    private val tools: ShareTools,
    private val exchange: SaveExchange,
) {
    /** What a run did: the emulators that got a save, and the games it now asks about that it didn't before. */
    data class Ran(
        val changed: Set<String> = emptySet(),
        val asks: Set<String> = emptySet(),
    )

    /** The emulators that a run for [pkg], or for all without it, looks at: those that share a console. */
    fun emulators(pkg: String? = null): List<String> {
        val on = settings().let { now -> now.watched.filter(now::backsUp) }.sorted()
        val consoles =
            on.associateWith {
                definitions
                    .forPackage(it)
                    ?.platforms
                    .orEmpty()
                    .toSet()
            }
        val wanted = if (pkg == null) consoles.values.flatten().toSet() else consoles[pkg].orEmpty()
        val shared = wanted.filter { console -> consoles.values.count { console in it } > 1 }.toSet()
        return on.filter { consoles.getValue(it).any(shared::contains) }
    }

    /** Looks at the [emulators] of [pkg] and gives each game's newest save to those that lack it. */
    suspend fun run(pkg: String? = null): Ran {
        val emulators = if (settings().sameSaves.any) emulators(pkg) else emptyList()
        val before = records.read()
        val seen = emulators.mapNotNull { name -> look(name, before)?.let { name to it } }.toMap()
        val steps =
            seen.values
                .flatMap { it.keys }
                .distinct()
                .associateWith { decide(it, seen, before) }
        records.update { it.after(steps, settings().sameSaves) }
        val changed = copy(steps)
        return Ran(changed, records.read().questions.keys - before.questions.keys)
    }

    /** The player chose the save of [pkg] for the game at [path], when it had [hash]. The next run acts on it. */
    fun answer(
        path: String,
        pkg: String,
        hash: String,
    ) {
        records.update { it.copy(answers = it.answers + (path to ShareAnswer(pkg, hash))) }
    }

    /**
     * Makes the save that [pkg] has now of the game at [path] the one the others get. False while the emulator is
     * open, or when it has none.
     */
    suspend fun prefer(
        path: String,
        pkg: String,
    ): Boolean {
        val hash = tools.with(pkg) { it.look(emptyMap(), path::equals) }?.get(path)?.hash
        if (hash != null) answer(path, pkg, hash)
        return hash != null
    }

    /** Null while the emulator is open or can't be reached. It gets its turn in a later run. */
    private suspend fun look(
        pkg: String,
        before: ShareRecords,
    ): Map<String, SeenSave>? =
        try {
            val known = before.games.mapNotNull { (path, save) -> save.members[pkg]?.let { path to it } }.toMap()
            tools.with(pkg) { side -> side.look(known) { settings().sameSaves.keeps(it) } }
        } catch (_: IOException) {
            null
        }

    /** Copies what is behind, one source at a time, and notes each emulator that got a save. */
    private suspend fun copy(steps: Map<String, SharePlan>): Set<String> {
        val changed = mutableSetOf<String>()
        steps.copiesBySource().forEach { (from, wanted) ->
            exchange.copy(from, wanted, same = true).forEach { (pkg, outcomes) ->
                val done = outcomes.filterValues { it == CopyOutcome.Copied }.keys
                if (done.isNotEmpty()) {
                    changed += pkg
                    noteCopied(pkg, done)
                }
            }
        }
        return changed
    }

    /** Reads what the emulator has now, so the next run doesn't take the copy for a save the player made. */
    private suspend fun noteCopied(
        pkg: String,
        paths: Set<String>,
    ) {
        val now =
            try {
                tools.with(pkg) { it.look(emptyMap(), paths::contains) }.orEmpty()
            } catch (_: IOException) {
                emptyMap()
            }
        records.update { all ->
            val reached = now.mapNotNull { (path, save) -> all.games[path]?.let { path to it.reached(pkg, save) } }
            all.copy(games = all.games + reached)
        }
    }
}
