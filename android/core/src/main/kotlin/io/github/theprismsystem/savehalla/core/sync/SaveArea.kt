package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.FlycastCards
import io.github.theprismsystem.savehalla.core.backup.GameTarget
import io.github.theprismsystem.savehalla.core.backup.SaveClaim
import io.github.theprismsystem.savehalla.core.backup.SaveClaims
import io.github.theprismsystem.savehalla.core.backup.SaveLocator
import io.github.theprismsystem.savehalla.core.backup.SaveSnapshot
import io.github.theprismsystem.savehalla.core.backup.UnknownSaves
import io.github.theprismsystem.savehalla.core.backup.isOf
import io.github.theprismsystem.savehalla.core.backup.packedIn
import io.github.theprismsystem.savehalla.core.backup.stateSlotAt
import io.github.theprismsystem.savehalla.core.backup.stemOf
import io.github.theprismsystem.savehalla.core.definitions.EmulatorDefinition
import io.github.theprismsystem.savehalla.core.definitions.holds
import io.github.theprismsystem.savehalla.core.definitions.isUnplayable
import io.github.theprismsystem.savehalla.core.definitions.plays
import io.github.theprismsystem.savehalla.core.library.LocalGame
import io.github.theprismsystem.savehalla.core.retroarch.CoreGroup
import io.github.theprismsystem.savehalla.core.retroarch.withStemIdentity

/** The saves in one place a run looks, and which games they can be of. */
internal sealed class SaveArea(
    protected val definition: EmulatorDefinition,
    protected val snapshot: SaveSnapshot,
    protected val cardIds: (String) -> List<String>,
) {
    /** The state files in the snapshot. */
    protected val states =
        snapshot.files.filter { path -> definition.states.any { it.holds(path, it.folder) } }

    protected fun hasState(target: GameTarget): Boolean = states.any { isStateOf(it, target) }

    protected fun isStateOf(
        path: String,
        target: GameTarget,
    ): Boolean = definition.stateSlotAt(path, target) != null

    /** Saves named after game IDs, below the save root's [folders], or kept on memory cards. */
    class ById(
        definition: EmulatorDefinition,
        snapshot: SaveSnapshot,
        private val folders: List<String>,
        cardIds: (String) -> List<String>,
    ) : SaveArea(definition, snapshot, cardIds) {
        /** Whether [game] can have a save here. An app can have a place like this for just one of its consoles. */
        fun mayHold(game: LocalGame): Boolean = definition.plays(game)

        fun claims(): Set<SaveClaim> {
            definition.packedIn(snapshot.files)?.let { packed ->
                return (snapshot.files.filter(packed.ofAny::holds) + states).map { SaveClaim(it) }.toSet()
            }
            val saves =
                snapshot.files.filter { path ->
                    val isSave =
                        folders.any { path.startsWith("$it/") } || FlycastCards.isCard(path) || SaveLocator.isCard(path)
                    isSave && !definition.isUnplayable(path)
                }
            val inStates = { path: String -> definition.states.any { it.holds(path, null) } }
            return SaveClaims.unclaimed(saves.filterNot(inStates), cardIds) + states.map { SaveClaim(it) }
        }

        fun claimsOf(
            game: LocalGame,
            among: Set<SaveClaim>,
        ): List<SaveClaim> {
            val target = GameTarget(game, 0, game.path)
            return among.filter { isSaveOf(it, target) || it.path in stateFiles && isStateOf(it.path, target) }
        }

        private fun isSaveOf(
            claim: SaveClaim,
            target: GameTarget,
        ): Boolean = definition.packedIn(snapshot.files)?.isOf(target, claim.path) ?: SaveClaims.isOf(claim, target)

        private val stateFiles = states.toSet()
    }

    /** Saves a core keeps in the folder of its [group], most of them named after the game's file. */
    class ByName(
        private val group: CoreGroup,
        snapshot: SaveSnapshot,
        cardIds: (String) -> List<String>,
    ) : SaveArea(group.definition, snapshot, cardIds) {
        private val saveFolder = checkNotNull(group.saveFolder)

        /** The full path of the save folder. */
        val folder = "${group.root}/$saveFolder"
        private val files =
            snapshot.files.filter { it.startsWith("$saveFolder/") }.map {
                it.removePrefix("$saveFolder/")
            }

        /** Lower-case, as a state counts whatever the case of its name. [holds] decides. */
        private val names =
            (files.flatMap(SaveClaims::stemsOfSave) + states.flatMap(SaveClaims::stemsIn))
                .map { it.lowercase() }
                .toSet()
        private val needsIds = files.any(SaveClaims::needsId)
        private val saves =
            SaveSnapshot(
                snapshot.entries.filterKeys { path -> definition.states.none { it.holds(path, saveFolder) } },
            )

        /** Whether [game] can have a save here, going by its name. */
        fun mayHold(game: LocalGame): Boolean =
            game.path in group.paths && (needsIds || stemOf(contentOf(game)).lowercase() in names)

        fun holds(game: LocalGame): Boolean {
            val platform = game.platform ?: definition.platforms.first()
            val target = GameTarget(game, 0, contentOf(game)).withStemIdentity(platform)
            val located = SaveLocator.locateByStem(listOf(target), saves, saveFolder, cardIds)
            return located.values.any { it.isNotEmpty() } || hasState(target)
        }

        /** The names of the saves directly in the folder that are of none of [games]. */
        fun withoutGame(games: List<LocalGame>): List<String> {
            val entries = files.filter { '/' !in it }.map { saves.entries["$saveFolder/$it"]?.copy(path = it) }
            return UnknownSaves.withoutGame(entries.filterNotNull(), games.map { stemOf(contentOf(it)) }.toSet())
        }

        private fun contentOf(game: LocalGame) = group.contents[game.path] ?: game.path
    }
}
