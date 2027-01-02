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
    /** Games left out, by path, each with the game whose stopped restore left their files half written. */
    val halfRestored: Map<String, GameKey> = emptyMap(),
) {
    /** This after a look that missed something: a file waits when another one of its game can have a save too. */
    fun partly(): Scanned {
        val held = settled.byAbsence
        return Scanned(targets.filter { it.game.path !in held }, plan.without(held), settled, held, halfRestored)
    }
}

/** Where the games' saves are. The [halfRestored] games, by path, are in neither [targets] nor [plan]. */
internal class Placed(
    val targets: List<GameTarget>,
    val plan: BackupPlan,
    val halfRestored: Map<String, GameKey>,
)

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
        val placed = placed(snapshot, pkg)
        val settled = OneFilePerRom.settle(placed.targets, placed.plan::filesOf)
        return Scanned(
            placed.targets.filter { it.game.path !in settled.leftOut },
            placed.plan.without(settled.leftOut),
            settled,
            halfRestored = placed.halfRestored,
        )
    }

    /** The plan for every game, those sharing a RomM game included. */
    suspend fun placed(
        snapshot: SaveSnapshot,
        pkg: String,
    ): Placed {
        // A game whose half-restored save is still waiting for its safety copy is left alone.
        val records = stores.records.read()
        val ready = matched.filter { GameKey(pkg, it.game.path) !in records.pendingPutBacks }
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
        val waiting = records.waitingFiles()
        val half = plan.halfRestored(targets) { access.waitsFor(waiting, "${place.root}/$it") }
        return Placed(targets.filter { it.game.path !in half }, plan.without(half.keys), half)
    }
}

/** Every save and state file [target] has in this plan. */
internal fun BackupPlan.filesOf(target: GameTarget): Set<String> =
    entries[target.game.path].orEmpty().keys + stateFiles[target.game.path].orEmpty().keys
