package io.github.theprismsystem.savehalla.core.sync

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
    val stale: List<String>,
) {
    val path: String get() = decision.target.game.path

    fun pulls(): Boolean = save == SyncAction.DOWNLOAD || states.any { it.second == SyncAction.DOWNLOAD }

    /** The conflict over the save, or over the state in [slot], with [local] here and what RomM has for it. */
    fun conflict(
        pkg: String,
        slot: Int?,
        local: Map<String, FileEntry>,
    ): Conflict {
        val target = decision.target
        val base =
            Conflict(
                path = target.game.path,
                romId = target.romId,
                pkg = pkg,
                slot = slot,
                localChangedAtMs = local.values.maxOfOrNull { it.mtimeMs },
                local = local,
            )
        return if (slot == null) {
            decision.remoteSave?.let(base::withRemote)
        } else {
            states
                .firstOrNull { it.first.slot == slot }
                ?.first
                ?.remote
                ?.let(base::withRemote)
        } ?: base
    }

    companion object {
        /** [files] gives the device's files of the save, for null, or of a state slot. */
        fun of(
            decision: GameDecision,
            answers: Map<String, Answer>,
            pkg: String,
            files: (Int?) -> Map<String, FileEntry>,
        ): TwoWayStep {
            val stale = mutableListOf<String>()

            fun standing(
                slot: Int?,
                id: Int?,
                updatedAt: String?,
            ): Choice? {
                val key = Conflicts.key(pkg, decision.target.game.path, slot)
                val answer = answers[key] ?: return null
                val holds = answer.holdsFor(files(slot), id, updatedAt)
                if (!holds) stale += key
                return answer.choice.takeIf { holds }
            }
            val saveAnswer = standing(null, decision.remoteSave?.id, decision.remoteSave?.updatedAt)
            val states =
                decision.states.map { state ->
                    state to resolve(state.action, standing(state.slot, state.remote?.id, state.remote?.updatedAt))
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
