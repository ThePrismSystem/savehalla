package io.github.theprismsystem.savehalla.core.share

import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedAs
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.sourceOf
import io.github.theprismsystem.savehalla.core.backup.syncedWith
import io.github.theprismsystem.savehalla.core.backup.withGame
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.helper.HelperUnavailable
import io.github.theprismsystem.savehalla.core.romm.RommTime
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.settings.SyncMode
import io.github.theprismsystem.savehalla.core.store.JsonFileStore
import java.io.IOException

/**
 * Keeps the save of a game the same in all its emulators, for the games the player wants that for. The records
 * change before a copy starts. So a run that ends partway leaves emulators that are behind, and the next one goes on.
 */
class SaveSharer(
    private val records: JsonFileStore<ShareRecords>,
    private val synced: JsonFileStore<SyncRecords>,
    private val settings: () -> Settings,
    private val definitions: () -> List<EmulatorDefinition>,
    private val tools: ShareTools,
    private val exchange: SaveExchange,
) {
    /** What a run did: the emulators whose save is now for RomM, and the games it asks about only since then. */
    data class Ran(
        val changed: Set<String> = emptySet(),
        val asks: Set<String> = emptySet(),
    )

    /** The emulators that a run for [pkg], or for all without it, looks at: those that share a console. */
    fun emulators(pkg: String? = null): List<String> {
        val on = settings().let { now -> now.watched.filter(now::backsUp) }.sorted()
        val consoles =
            on.associateWith {
                definitions()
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
        val before = records.update { it.parting(System.currentTimeMillis(), ::canShare) }
        val looks = emulators.mapNotNull { name -> look(name, before)?.let { name to it } }.toMap()
        val seen = looks.mapValues { it.value.saves }
        val known = before.withPulled(seen, synced.read())
        val on = emulators().toSet()
        val steps =
            seen.values
                .flatMap { it.keys }
                .distinct()
                .associateWith { decide(it, seen, known, on) }
        // Before the answer is gone from the records, as a run can end at any point.
        val chosen =
            steps.mapNotNull { (path, plan) ->
                plan.source?.takeIf { choose(path, it, plan.saves.getValue(it)) }
            }
        records.update { it.copy(games = known.games).after(steps, settings().sameSaves) }
        val outcomes = mutableMapOf<String, Map<String, CopyOutcome>>()
        val changed = copy(steps) { pkg, of -> outcomes[pkg] = outcomes[pkg].orEmpty() + of } + chosen
        records.update { it.failing(looks, outcomes, settings().sameSaves, on) }
        return Ran(changed, records.read().questions.keys - before.questions.keys)
    }

    /** One that isn't supported any more may have been able to. */
    private fun canShare(
        pkg: String,
        other: String,
    ): Boolean {
        val one = definitions().forPackage(pkg) ?: return true
        return definitions().forPackage(other)?.let(one::sharesWith) ?: true
    }

    /** The player chose the save of [pkg] for the game at [path], when it had [hash]. The next run acts on it. */
    fun answer(
        path: String,
        pkg: String,
        hash: String,
        over: Set<String>,
    ) {
        records.update { it.copy(answers = it.answers + (path to ShareAnswer(pkg, hash, over))) }
    }

    /**
     * Makes the [save] the player chose in [from] go to RomM as the newest, when RomM has a newer one of the
     * emulators that can use it. All of them count that one as weighed, also one that is open now. Else the next
     * sync would put it back. False when the chosen one is RomM's newest already.
     */
    private fun choose(
        path: String,
        from: String,
        save: SeenSave,
    ): Boolean {
        val all = synced.read()
        val family = SaveFamilies.layoutsWith(save.layout, save.platform.orEmpty())
        val emulators =
            settings().watched.filter { pkg ->
                val layout = all.game(pkg, path)?.let { it.layout ?: definitions().forPackage(pkg)?.layout }
                pkg == from || layout in family
            }
        val inRomm =
            emulators.mapNotNull { pkg -> SyncedAs.of(all.game(pkg, path))?.let { pkg to it } }.filter { (_, save) ->
                settings().mode == SyncMode.BACKUP_ONLY || save.slot == Settings.SHARED_SLOT
            }
        val (pkgOfNewest, newest) =
            inRomm
                .maxByOrNull { (_, save) -> save.updatedAt?.let(RommTime::epochMs) ?: 0 }
                ?.takeIf { (_, save) -> save.base != all.game(from, path)?.base } ?: return false
        val romId = checkNotNull(all.game(pkgOfNewest, path)).romId
        synced.update { records ->
            // The chosen save gets a record even if it never synced, else its first sync would ask again.
            emulators.filter { it == from || records.game(it, path) != null }.fold(records) { now, pkg ->
                now.withGame(path, romId, pkg) {
                    it
                        .syncedWith(newest.base, newest.slot, newest.updatedAt, newest.layout)
                        .copy(putBackHere = it.putBackHere || pkg == from)
                }
            }
        }
        return true
    }

    /** Null while the emulator is open or nothing can be reached. It gets its turn in a later run. */
    private suspend fun look(
        pkg: String,
        before: ShareRecords,
    ): Look? =
        try {
            val known = before.games.mapNotNull { (path, save) -> save.members[pkg]?.let { path to it } }.toMap()
            tools.with(pkg) { side -> side.look(known) { settings().sameSaves.keeps(it) } }
        } catch (_: HelperUnavailable) {
            null
        } catch (_: OutOfReach) {
            null
        } catch (e: IOException) {
            Look(emptyMap(), problem = e.message.orEmpty())
        }

    /**
     * Copies what is behind, one source at a time, and notes each emulator that got a save. [onEnd] hears how the
     * copies to each went.
     */
    private suspend fun copy(
        steps: Map<String, SharePlan>,
        onEnd: (pkg: String, Map<String, CopyOutcome>) -> Unit,
    ): Set<String> {
        val changed = mutableSetOf<String>()
        val files = RunFiles { pkg, path -> steps.getValue(path).saves[pkg]?.files }
        steps.copiesBySource().forEach { (from, wanted) ->
            exchange.copy(from, wanted, same = true, files).forEach { (pkg, outcomes) ->
                onEnd(pkg, outcomes)
                val done = outcomes.filterValues { it == CopyOutcome.Copied }.keys
                val hashes =
                    done.associateWith {
                        steps
                            .getValue(it)
                            .saves
                            .getValue(from)
                            .hash
                            .orEmpty()
                    }
                if (done.isNotEmpty() && noteCopied(pkg, from, hashes)) changed += pkg
            }
        }
        return changed
    }

    /**
     * Reads what the emulator has now, so the next run doesn't take a copy for a save the player made. The copies
     * are of the saves in [from] with these [hashes], by the game's path. One that RomM lacks is left to its source
     * to send. False when none of the saves can be found there.
     */
    private suspend fun noteCopied(
        pkg: String,
        from: String,
        hashes: Map<String, String>,
    ): Boolean {
        val now =
            try {
                tools.with(pkg) { it.look(emptyMap(), hashes::containsKey) }?.saves
            } catch (_: IOException) {
                null
            }
        synced.update { all ->
            val waiting =
                now.orEmpty().mapNotNull { (path, save) ->
                    val key = GameKey(pkg, path)
                    val copy = save.hash?.let { all.sourceOf(from, path, hashes.getValue(path), it) }
                    all.games[key]?.takeIf { it.putBackHere && copy != null && copy.pkg != pkg }?.let {
                        key to
                            it.copy(
                                putBackHere = false,
                                snapshot = it.snapshot + save.files,
                                layout = save.layout,
                                saveFolders = save.place.folders,
                                profile = save.place.profile,
                                copyOf = copy,
                            )
                    }
                }
            all.copy(games = all.games + waiting)
        }
        records.update { all ->
            val reached =
                now.orEmpty().mapNotNull { (path, save) ->
                    all.games[path]?.let {
                        path to
                            it.reached(pkg, save)
                    }
                }
            all.copy(games = all.games + reached)
        }
        return now == null || now.values.any { it.hash != null }
    }
}
