package io.github.theprismsystem.savehalla.core.sync

import io.github.theprismsystem.savehalla.core.backup.ConflictKey
import io.github.theprismsystem.savehalla.core.backup.GameKey
import io.github.theprismsystem.savehalla.core.backup.changedAtMs
import io.github.theprismsystem.savehalla.core.helper.FileEntry

/**
 * One game's two-way decision with the player's answers applied. [stale] are the keys of answers given
 * about other copies than the ones there now, which count no longer.
 */
internal data class TwoWayStep(
    val decision: GameDecision,
    val save: SyncAction,
    val saveAnswer: Choice?,
    val states: List<Pair<StateDecision, SyncAction>>,
    val stale: List<ConflictKey>,
    /** RomM's save replaces the device's even where sigil sees a change: the restore of it came undone. */
    val again: Boolean = false,
) {
    val path: String get() = decision.target.game.path

    fun pulls(): Boolean = save == SyncAction.DOWNLOAD || states.any { it.second == SyncAction.DOWNLOAD }

    /** The conflict over the save, or over [state], with [local] here since [changedAtMs] and what RomM has for it. */
    fun conflict(
        pkg: String,
        state: StateDecision?,
        local: Map<String, FileEntry>,
        changedAtMs: Long? = local.changedAtMs(),
    ): Conflict {
        val target = decision.target
        val base =
            Conflict(
                path = target.game.path,
                romId = target.romId,
                pkg = pkg,
                slot = state?.slot,
                statePath = state?.path,
                localChangedAtMs = changedAtMs,
                local = local,
            )
        val known =
            if (state == null) decision.remoteSave?.let(base::withRemote) else state.remote?.let(base::withRemote)
        return known ?: base
    }

    companion object {
        /** [files] gives the device's files of the save, for null, or of a state. */
        fun of(
            decision: GameDecision,
            answers: Map<ConflictKey, Answer>,
            pkg: String,
            files: (StateDecision?) -> Map<String, FileEntry>,
        ): TwoWayStep {
            val stale = mutableListOf<ConflictKey>()

            fun standing(
                state: StateDecision?,
                id: Int?,
                updatedAt: String?,
            ): Choice? {
                val key = ConflictKey(GameKey(pkg, decision.target.game.path), state?.path)
                val answer = answers[key] ?: return null
                val holds = answer.holdsFor(files(state), id, updatedAt)
                if (!holds) stale += key
                return answer.choice.takeIf { holds }
            }
            val saveAnswer = standing(null, decision.remoteSave?.id, decision.remoteSave?.updatedAt)
            val states =
                decision.states.map { state ->
                    state to resolve(state.action, standing(state, state.remote?.id, state.remote?.updatedAt))
                }
            return TwoWayStep(decision, resolve(decision.save, saveAnswer), saveAnswer, states, stale)
        }

        /** The answer overrides the decision: RomM's copy comes down, or the device's goes up. */
        private fun resolve(
            action: SyncAction,
            answer: Choice?,
        ): SyncAction =
            when (answer) {
                Choice.KEEP_ROMM -> SyncAction.DOWNLOAD
                Choice.KEEP_DEVICE -> SyncAction.UPLOAD
                null -> action
            }
    }
}
