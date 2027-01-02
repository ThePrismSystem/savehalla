package io.github.theprismsystem.savehalla.core.launch

import io.github.theprismsystem.savehalla.core.backup.BackupPlan
import io.github.theprismsystem.savehalla.core.backup.EmulatorRun
import io.github.theprismsystem.savehalla.core.backup.GameRecord
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SyncRecords
import io.github.theprismsystem.savehalla.core.backup.SyncedBase
import io.github.theprismsystem.savehalla.core.backup.areEmpty
import io.github.theprismsystem.savehalla.core.backup.base
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.backup.forPackage
import io.github.theprismsystem.savehalla.core.backup.forRom
import io.github.theprismsystem.savehalla.core.backup.holdSave
import io.github.theprismsystem.savehalla.core.backup.isOnSharedCard
import io.github.theprismsystem.savehalla.core.backup.withCopiesSettled
import io.github.theprismsystem.savehalla.core.helper.FileEntry
import io.github.theprismsystem.savehalla.core.romm.RommException
import io.github.theprismsystem.savehalla.core.romm.RommSave
import io.github.theprismsystem.savehalla.core.romm.SaveSource
import io.github.theprismsystem.savehalla.core.settings.Settings
import io.github.theprismsystem.savehalla.core.share.layoutsByRom
import io.github.theprismsystem.savehalla.core.sync.CommonSaves
import io.github.theprismsystem.savehalla.core.sync.RemoteView
import io.github.theprismsystem.savehalla.core.sync.SyncAction
import io.github.theprismsystem.savehalla.core.sync.TwoWayPlanner
import io.github.theprismsystem.savehalla.core.sync.Weighed
import io.github.theprismsystem.savehalla.core.sync.askedAbout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * One emulator's run, matched games and what one walk of its save root found, for [LaunchCheck]. The [halfRestored]
 * games, by path, aren't among the targets until their files are back as before a restore that stopped.
 */
class LaunchGlance(
    val run: EmulatorRun,
    val targets: List<GameTarget>,
    val plan: BackupPlan,
    val halfRestored: Set<String> = emptySet(),
) {
    /** The game the file at [gamePath] is, or is a disc of. */
    fun targetOf(gamePath: String): GameTarget? = targets.firstOrNull { gamePath in it.paths }
}

/** What a look at an emulator's save folders gave. [problem] is why some were left out. */
class LaunchGlances(
    val seen: List<LaunchGlance>,
    val problem: String? = null,
) {
    /** Whether the save of the game at [gamePath] is left out as it is half restored. */
    fun isHalfRestored(gamePath: String): Boolean = seen.any { gamePath in it.halfRestored }
}

/** The glance whose games include the one at [gamePath]. */
fun List<LaunchGlance>.holding(gamePath: String): LaunchGlance? = firstOrNull { it.targetOf(gamePath) != null }

sealed interface LaunchDecision {
    data object Resume : LaunchDecision

    data class Offer(
        val games: List<LaunchOffer>,
    ) : LaunchDecision
}

/** RomM's newer save for a game, whose save on this device is [local]. [conflict] when that changed too. */
data class LaunchOffer(
    val target: GameTarget,
    val remote: RommSave,
    val conflict: Boolean,
    val local: Map<String, FileEntry> = emptyMap(),
    /** Whether the save is on a card with other games' saves, whose date can be that of another game. */
    val isOnSharedCard: Boolean = false,
) {
    /** When the save on this device last changed, where that is known. */
    val hereMs: Long? get() = if (isOnSharedCard) null else local.changedAtMs()

    /** Whether the player's answer replaces the files here even where sigil sees a change. Empty ones are no save. */
    val overwrites: Boolean get() = conflict || local.areEmpty()
}

/**
 * Asks RomM, while a starting emulator is held, whether it has a newer save for any of the
 * emulator's games. A check that fails or takes longer than [BUDGET_MS] lets the game start with the
 * device's saves, and the next sync notices the difference.
 */
class LaunchCheck(
    private val source: SaveSource,
    private val records: () -> SyncRecords,
    private val glance: suspend (pkg: String) -> List<LaunchGlance>,
    private val settings: () -> Settings = { Settings() },
    private val log: (String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** [sameGames] tells whether RomM's games with these IDs are still the ones that were matched. */
    suspend fun check(
        pkg: String,
        deviceId: String,
        sameGames: suspend (Set<Int>) -> Boolean = { true },
    ): LaunchDecision {
        val started = now()
        var walkedMs: Long? = null
        return try {
            withTimeoutOrNull(BUDGET_MS) { decide(pkg, deviceId, sameGames) { walkedMs = now() - started } }
                ?: LaunchDecision.Resume.also {
                    // Says how often the question can't be asked in time, and whether the walk is why.
                    val walk = walkedMs?.let { "the walk took $it ms" } ?: "the walk hadn't finished"
                    log("The launch check of $pkg gave up after $BUDGET_MS ms; $walk")
                }
        } catch (e: RommException) {
            failed(pkg, e)
        } catch (e: IOException) {
            failed(pkg, e)
        }
    }

    private fun failed(
        pkg: String,
        e: Exception,
    ): LaunchDecision {
        log("The launch check of $pkg failed: ${e.message}")
        return LaunchDecision.Resume
    }

    private suspend fun decide(
        pkg: String,
        deviceId: String,
        sameGames: suspend (Set<Int>) -> Boolean,
        walked: () -> Unit,
    ): LaunchDecision {
        val seen = glance(pkg)
        walked()
        val ids =
            seen
                .flatMap { it.targets }
                .map { it.romId }
                .distinct()
        val offers =
            if (ids.isEmpty()) {
                emptyList()
            } else {
                // One listing for every folder. Each folder's games are decided by their own
                // layout.
                val saves = source.saves(ids, Settings.SHARED_SLOT, deviceId)
                val all = records().withCopiesSettled(pkg, settings(), now)
                val known = all.forPackage(pkg)
                val asked = all.askedAbout(pkg)
                seen.flatMap { offersIn(it, saves, known, asked, deviceId) }.ofSameGames(saves, known, sameGames)
            }
        return if (offers.isEmpty()) LaunchDecision.Resume else LaunchDecision.Offer(offers)
    }

    /**
     * These offers, without those of games whose ID can be another game's in RomM by now. The next sync settles which
     * game each one is.
     */
    private suspend fun List<LaunchOffer>.ofSameGames(
        saves: List<RommSave>,
        known: Map<String, GameRecord>,
        sameGames: suspend (Set<Int>) -> Boolean,
    ): List<LaunchOffer> {
        val remote = RemoteView(emptyMap(), emptyMap(), all = saves)
        val doubtful = filter { remote.lacksSaveOf(known[it.target.game.path].forRom(it.target.romId)) }
        val ids = doubtful.map { it.target.romId }.toSet()
        return if (ids.isEmpty() || sameGames(ids)) this else this - doubtful.toSet()
    }

    private fun offersIn(
        seen: LaunchGlance,
        saves: List<RommSave>,
        known: Map<String, GameRecord>,
        asked: Set<String>,
        deviceId: String,
    ): List<LaunchOffer> {
        val definition = seen.run.definition
        val remote =
            RemoteView.of(
                saves,
                emptyList(),
                definition.layout,
                definition.usableMakers(seen.run.pkg),
                layoutsOf = settings().layoutsByRom(seen.targets, definition.layout),
            )
        val common = CommonSaves(seen.targets, remote)
        val files = { game: GameTarget -> seen.plan.entries[game.game.path].orEmpty() }
        return TwoWayPlanner(seen.run, deviceId).decide(seen.targets, seen.plan, known, remote, asked).mapNotNull {
            // A question about the save last synced isn't about a newer one. The sync after the game asks it.
            val base = known[it.target.game.path].forRom(it.target.romId)?.base
            val newer = it.remoteSave != null && SyncedBase.of(it.remoteSave) != base
            val asks = it.save == SyncAction.DOWNLOAD || (it.save == SyncAction.CONFLICT && newer)
            it.remoteSave
                ?.takeIf { save ->
                    asks && !common.isOldOfAnother(it.target, save) { game -> files(game).keys }
                }?.let { save ->
                    val isSure =
                        common.weigh(it.target, save, known) { game ->
                            files(game)
                                .takeIf { here ->
                                    here.holdSave()
                                }.orEmpty()
                                .keys
                        } ==
                            Weighed.FINE
                    LaunchOffer(
                        it.target,
                        save,
                        it.save == SyncAction.CONFLICT || !isSure,
                        files(it.target),
                        seen.plan.isOnSharedCard(it.target),
                    )
                }
        }
    }

    companion object {
        const val BUDGET_MS = 2_000L
    }
}
