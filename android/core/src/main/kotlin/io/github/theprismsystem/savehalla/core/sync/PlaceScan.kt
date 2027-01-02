package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.BackupPlanner
import io.github.theprismsystem.savehalla.core.backup.CardTitles
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveLocator
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.game
import io.github.theprismsystem.savehalla.core.backup.locate
import io.github.theprismsystem.savehalla.core.backup.packedIn
import io.github.theprismsystem.savehalla.core.definitions.forPackage
import io.github.theprismsystem.savehalla.core.definitions.holds

/** The games that sync, the plan for them, and what became of those sharing a RomM game. */
internal class Scanned(
    val targets: List<GameTarget>,
    val plan: BackupPlan,
    val settled: OneFilePerRom.Settled,
    /** Games with a save that waits, by path. */
    val held: Set<String> = emptySet(),
) {
    /** This after a look that missed something: a file waits when another one of its game can have a save too. */
    fun partly(): Scanned {
        val held = settled.byAbsence
        return Scanned(targets.filter { it.game.path !in held }, plan.without(held), settled, held)
    }
}

/** Places the matched games' saves in a snapshot of the save root and plans their backup. */
internal class PlaceScan(
    private val stores: SyncStores,
    private val place: SyncPlace,
    private val access: SaveRootAccess,
    private val matched: List<GameTarget>,
    private val cardIds: (String) -> List<String>,
) {
    private val definition = place.definition
    private val stemFolder = place.named

    suspend fun plan(
        snapshot: SaveSnapshot,
        pkg: String,
    ): Scanned {
        val (targets, plan) = placed(snapshot, pkg)
        val settled = OneFilePerRom.settle(targets, plan::filesOf)
        return Scanned(
            targets.filter { it.game.path !in settled.leftOut },
            plan.without(settled.leftOut),
            settled,
        )
    }

    /** The plan for every game, those sharing a RomM game included. */
    suspend fun placed(
        snapshot: SaveSnapshot,
        pkg: String,
    ): Pair<List<GameTarget>, BackupPlan> {
        // A game whose half-restored save is still waiting for its safety copy is left alone.
        val records = stores.records.read()
        // So is another file of its RomM game, which would sync as if this one had no save.
        val waiting = records.pendingPutBacks.keys.filter { it.pkg == pkg }
        val roms =
            waiting.mapNotNull { records.games[it]?.romId } +
                matched.filter { GameKey(pkg, it.game.path) in waiting }.map { it.romId }
        val ready = matched.filter { it.romId !in roms }
        val targets =
            if (definition.cardsNamedByTitle) {
                // A copy of a card is older than the one the emulator writes.
                val cards = snapshot.files.sortedByDescending { snapshot.entries.getValue(it).mtimeMs }
                ready.map { target ->
                    CardTitles.contentPathFor(target, cardIds, cards)?.let { target.copy(contentPath = it) }
                        ?: target
                }
            } else if (stemFolder != null) {
                ready.map { SaveLocator.byPlayedDisc(it, snapshot, stemFolder) }
            } else {
                ready
            }
        // State files carry the game's ID in their names too. They upload as states, not
        // through sigil.
        val saves =
            SaveSnapshot(
                snapshot.entries.filterKeys { path -> definition.states.none { it.holds(path, stemFolder) } },
            )
        val located =
            stemFolder?.let { SaveLocator.locateByStem(targets, saves, it, cardIds) }
                ?: definition.packedIn(saves.files)?.locate(targets, saves)
                ?: SaveLocator.locate(targets, saves, cardIds)
        val plan =
            BackupPlanner {
                access.sha256("${place.root}/$it")
            }.plan(definition, targets, located, snapshot, records.forPackage(pkg))
        return targets to plan
    }
}

/** Every save and state file [target] has in this plan. */
internal fun BackupPlan.filesOf(target: GameTarget): Set<String> =
    entries[target.game.path].orEmpty().keys + stateFiles[target.game.path].orEmpty().keys
